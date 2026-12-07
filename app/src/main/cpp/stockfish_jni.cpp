#include <jni.h>
#include <cstring>
#include <string>
#include <sys/types.h>

extern "C" {
int stockfish_init(); int stockfish_main(); char* stockfish_stdout_read(); ssize_t stockfish_stdin_write(char*);
int stockfish_light_init(); int stockfish_light_main(); char* stockfish_light_stdout_read(); ssize_t stockfish_light_stdin_write(char*);
}

extern "C" JNIEXPORT jint JNICALL Java_com_example_chess_StockfishNative_init(JNIEnv*, jclass, jboolean lite) {
    return lite ? stockfish_light_init() : stockfish_init();
}
extern "C" JNIEXPORT jint JNICALL Java_com_example_chess_StockfishNative_run(JNIEnv*, jclass, jboolean lite) {
    return lite ? stockfish_light_main() : stockfish_main();
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_example_chess_StockfishNative_readBytes(JNIEnv* env, jclass, jboolean lite) {
    const char* chunk = lite ? stockfish_light_stdout_read() : stockfish_stdout_read();
    if (!chunk) return nullptr;
    const size_t len = std::strlen(chunk);
    const jsize jlen = static_cast<jsize>(len);
    jbyteArray out = env->NewByteArray(jlen);
    if (!out) return nullptr;
    if (jlen > 0) {
        env->SetByteArrayRegion(out, 0, jlen, reinterpret_cast<const jbyte*>(chunk));
    }
    return out;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_example_chess_StockfishNative_write(JNIEnv* env, jclass, jboolean lite, jstring value) {
    if (!value) return false;
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return false;
    std::string line(chars);
    env->ReleaseStringUTFChars(value, chars);
    line.push_back('\n');
    auto written = lite ? stockfish_light_stdin_write(line.data()) : stockfish_stdin_write(line.data());
    return written == static_cast<ssize_t>(line.size());
}
