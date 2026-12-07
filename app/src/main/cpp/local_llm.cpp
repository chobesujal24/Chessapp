#include <jni.h>
#include <atomic>
#include <memory>
#include <string>
#include <vector>
#include <algorithm>
#include <exception>
#include "llama.h"
#include "chat.h"

namespace {
struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    std::atomic<bool> stop{false};
    ~Engine() { if (ctx) llama_free(ctx); if (model) llama_model_free(model); }
};
void fail(JNIEnv * env, const char * text) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls) env->ThrowNew(cls, text);
}
std::string bytes(JNIEnv * env, jbyteArray array) {
    if (!array) return {};
    const jsize size = env->GetArrayLength(array);
    std::string s(size, '\0');
    env->GetByteArrayRegion(array, 0, size, reinterpret_cast<jbyte *>(s.data()));
    return s;
}
bool aborted(void * ptr) { return static_cast<Engine *>(ptr)->stop.load(); }
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_coach_LocalGgufNative_nativeLoad(JNIEnv * env, jobject, jbyteArray path, jint context, jint threads) {
    try {
        llama_backend_init();
        auto engine = std::make_unique<Engine>();
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        const auto modelPath = bytes(env, path);
        engine->model = llama_model_load_from_file(modelPath.c_str(), mp);
        if (!engine->model) { fail(env, "Could not load GGUF model (unsupported or damaged model)"); return 0; }
        auto cp = llama_context_default_params();
        cp.n_ctx = std::clamp(context, 512, 8192);
        cp.n_batch = std::min(512, static_cast<int>(cp.n_ctx));
        cp.n_threads = std::clamp(threads, 1, 8);
        cp.n_threads_batch = cp.n_threads;
        cp.abort_callback = aborted;
        cp.abort_callback_data = engine.get();
        engine->ctx = llama_init_from_model(engine->model, cp);
        if (!engine->ctx) { fail(env, "Could not allocate model context; try a smaller model"); return 0; }
        return reinterpret_cast<jlong>(engine.release());
    } catch (const std::exception & e) { fail(env, e.what()); return 0; }
      catch (...) { fail(env, "Unexpected native error loading GGUF model"); return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_coach_LocalGgufNative_nativeStop(JNIEnv *, jobject, jlong handle) {
    if (auto * e = reinterpret_cast<Engine *>(handle)) e->stop.store(true);
}
extern "C" JNIEXPORT void JNICALL
Java_com_example_coach_LocalGgufNative_nativeFree(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Engine *>(handle);
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_example_coach_LocalGgufNative_nativeGenerate(JNIEnv * env, jobject, jlong handle, jbyteArray system, jbyteArray user,
                                                        jint maxTokens, jfloat temperature, jfloat topP) {
    auto * e = reinterpret_cast<Engine *>(handle);
    if (!e || !e->ctx || !e->model) { fail(env, "Model not loaded"); return nullptr; }
    try {
        // Each alert is independent: prevent an old board position leaking into a new request.
        llama_memory_clear(llama_get_memory(e->ctx), true);
        auto tmpls = common_chat_templates_init(e->model, "");
        common_chat_templates_inputs inputs;
        inputs.use_jinja = true;
        inputs.enable_thinking = false;
        common_chat_msg sys; sys.role = "system"; sys.content = bytes(env, system);
        common_chat_msg usr; usr.role = "user"; usr.content = bytes(env, user);
        inputs.messages = {sys, usr};
        auto formatted = common_chat_templates_apply(tmpls.get(), inputs).prompt.str();
        const auto * vocab = llama_model_get_vocab(e->model);
        int n = -llama_tokenize(vocab, formatted.c_str(), formatted.size(), nullptr, 0, true, true);
        if (n <= 0 || n + 1 >= static_cast<int>(llama_n_ctx(e->ctx))) { fail(env, "Prompt exceeds local model context"); return nullptr; }
        std::vector<llama_token> tokens(n);
        if (llama_tokenize(vocab, formatted.c_str(), formatted.size(), tokens.data(), n, true, true) < 0) { fail(env, "Tokenization failed"); return nullptr; }
        auto sp = llama_sampler_chain_default_params();
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp), llama_sampler_free);
        if (temperature <= 0.0f) llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
        else {
            llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_k(50));
            llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_p(std::clamp(topP, 0.1f, 1.0f), 1));
            llama_sampler_chain_add(sampler.get(), llama_sampler_init_temp(std::clamp(temperature, 0.01f, 1.5f)));
            llama_sampler_chain_add(sampler.get(), llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        }
        int processed = 0;
        while (processed < n && !e->stop.load()) {
            const int size = std::min(512, n - processed);
            if (llama_decode(e->ctx, llama_batch_get_one(tokens.data() + processed, size)) != 0) {
                if (e->stop.load()) return nullptr;
                fail(env, "Model failed to process prompt"); return nullptr;
            }
            processed += size;
        }
        std::string output;
        const int limit = std::min(std::clamp(static_cast<int>(maxTokens), 1, 1024), static_cast<int>(llama_n_ctx(e->ctx)) - n - 1);
        for (int i = 0; i < limit && !e->stop.load(); ++i) {
            const llama_token token = llama_sampler_sample(sampler.get(), e->ctx, -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            char piece[1024];
            const int len = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
            if (len < 0) { fail(env, "Generated token was too large"); return nullptr; }
            output.append(piece, len);
            llama_token next = token;
            if (llama_decode(e->ctx, llama_batch_get_one(&next, 1)) != 0) {
                if (e->stop.load()) return nullptr;
                fail(env, "Model generation failed"); return nullptr;
            }
        }
        if (e->stop.load()) return nullptr;
        auto out = env->NewByteArray(output.size());
        if (out) env->SetByteArrayRegion(out, 0, output.size(), reinterpret_cast<const jbyte *>(output.data()));
        return out;
    } catch (const std::exception & ex) { fail(env, ex.what()); return nullptr; }
      catch (...) { fail(env, "Unexpected native error generating response"); return nullptr; }
}
extern "C" JNIEXPORT void JNICALL
Java_com_example_coach_LocalGgufNative_nativeResetStop(JNIEnv *, jobject, jlong handle) {
    if (auto * e = reinterpret_cast<Engine *>(handle)) e->stop.store(false);
}
