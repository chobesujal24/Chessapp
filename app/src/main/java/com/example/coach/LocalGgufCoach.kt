package com.example.coach

import com.example.chess.CoachPayload
import com.example.data.LlmAdvancedConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** JNI entry points; the 32-bit build intentionally does not implement these methods. */
internal object LocalGgufNative {
    init { System.loadLibrary("acas_llm") }
    external fun nativeLoad(path: ByteArray, context: Int, threads: Int): Long
    external fun nativeGenerate(handle: Long, system: ByteArray, user: ByteArray, maxTokens: Int, temperature: Float, topP: Float): ByteArray?
    external fun nativeStop(handle: Long)
    external fun nativeResetStop(handle: Long)
    external fun nativeFree(handle: Long)
}

enum class LocalGgufPhase { LOADING, GENERATING }

/** One serialized owner for the native context; JNI decoding never runs on the UI thread. */
class LocalGgufCoach {
    companion object {
        private val executor = Executors.newSingleThreadExecutor { Thread(it, "local-gguf").apply { isDaemon = true } }
        private val lock = Any()
        private var handle = 0L
        private var loadedKey = ""
    }

    suspend fun answer(
        path: String,
        persona: NpcPersona,
        prompt: String,
        config: LlmAdvancedConfig,
        onPhase: (LocalGgufPhase) -> Unit = {}
    ): String =
        suspendCancellableCoroutine { continuation ->
            var ownedHandle = 0L // guarded by lock, so cancellation cannot stop another request
            continuation.invokeOnCancellation {
                synchronized(lock) { if (ownedHandle != 0L) runCatching { LocalGgufNative.nativeStop(ownedHandle) } }
            }
            executor.execute {
                if (!continuation.isActive) return@execute
                try {
                    val file = File(path)
                    require(file.isFile && file.extension.equals("gguf", true)) { "Select a GGUF model" }
                    val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}|${config.contextSize}|${config.threads}"
                    if (key != loadedKey) {
                        if (continuation.isActive) onPhase(LocalGgufPhase.LOADING)
                        synchronized(lock) {
                            if (handle != 0L) LocalGgufNative.nativeFree(handle)
                            handle = 0L
                            loadedKey = ""
                        }
                        val newHandle = LocalGgufNative.nativeLoad(file.absolutePath.toByteArray(), config.contextSize, config.threads)
                        check(newHandle != 0L) { "Local model could not be loaded" }
                        synchronized(lock) { handle = newHandle; loadedKey = key }
                    }
                    synchronized(lock) {
                        ownedHandle = handle
                        LocalGgufNative.nativeResetStop(handle)
                        if (!continuation.isActive) LocalGgufNative.nativeStop(handle)
                    }
                    if (!continuation.isActive) {
                        synchronized(lock) { ownedHandle = 0L }
                        return@execute
                    }
                    onPhase(LocalGgufPhase.GENERATING)
                    val system = "${persona.systemPrompt} ${config.customSystemPrompt} Be concise, practical and chess-accurate; do not invent moves.".trim()
                    val result = LocalGgufNative.nativeGenerate(handle, system.toByteArray(), prompt.toByteArray(), config.maxPredictTokens, config.temperature, config.topP)
                    synchronized(lock) { ownedHandle = 0L }
                    if (continuation.isActive) {
                        val answer = result?.toString(Charsets.UTF_8)?.trim().orEmpty()
                        check(answer.isNotEmpty()) { "The local model returned an empty answer" }
                        continuation.resume(answer)
                    }
                } catch (t: Throwable) {
                    synchronized(lock) { ownedHandle = 0L }
                    // Resume first so the caller never hangs, even for Errors that escaped the
                    // old Exception/LinkageError catches (e.g. OutOfMemoryError while decoding
                    // a large answer) and would otherwise kill the executor thread silently.
                    if (continuation.isActive) continuation.resumeWithException(localGgufFailure(t))
                    // Fatal VM errors must still surface after the coroutine has been resumed.
                    if (isFatalVmError(t)) throw t
                }
            }
        }

    fun close() {
        executor.execute {
            synchronized(lock) {
                if (handle != 0L) runCatching { LocalGgufNative.nativeFree(handle) }
                handle = 0L
                loadedKey = ""
            }
        }
    }
}

/** Maps a failure from the native GGUF runtime to the exception surfaced to the caller. */
internal fun localGgufFailure(t: Throwable): Throwable = when (t) {
    is LinkageError -> IllegalStateException("Local GGUF runtime is unavailable on this device", t)
    is Exception -> t
    else -> IllegalStateException("Local GGUF generation failed", t)
}

/** Only fatal VM errors (OOM, stack overflow, internal errors) are rethrown after resuming. */
internal fun isFatalVmError(t: Throwable): Boolean = t is VirtualMachineError

internal fun localCoachContext(payload: CoachPayload?): String = if (payload == null) "" else
    "Side to move: ${payload.sideToMove}. Best move: ${payload.bestMoveSan}. Evaluation: ${payload.evalAfterCp} centipawns. " +
        "Threat: ${payload.opponentThreat.ifBlank { "none" }}. Line: ${payload.pvLineSpoken.take(4).joinToString(", ")}. "
