package com.example.chess

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Read the shipped mono PCM resources without assuming every WAV has a 44-byte header. */
internal fun decodeChessPcmWav(bytes: ByteArray, expectedSampleRate: Int = 44100): ShortArray? {
    if (bytes.size < 12 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
        String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") return null
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    var offset = 12
    var supportedFormat = false
    var dataOffset = -1
    var dataSize = 0
    while (offset <= bytes.size - 8) {
        val id = String(bytes, offset, 4, Charsets.US_ASCII)
        val size = b.getInt(offset + 4).toLong() and 0xffffffffL
        val start = offset + 8
        if (size > bytes.size.toLong() - start) return null
        if (id == "fmt " && size >= 16) {
            supportedFormat = b.getShort(start).toInt() == 1 && b.getShort(start + 2).toInt() == 1 &&
                b.getInt(start + 4) == expectedSampleRate && b.getShort(start + 14).toInt() == 16
        } else if (id == "data") {
            dataOffset = start
            dataSize = size.toInt()
        }
        val next = start.toLong() + size + (size and 1)
        if (next > bytes.size) return null
        offset = next.toInt()
    }
    if (!supportedFormat || dataOffset < 0 || dataSize < 2 || dataSize % 2 != 0) return null
    return ShortArray(dataSize / 2) { b.getShort(dataOffset + it * 2) }
}
