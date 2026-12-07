package com.example.chess;

import java.nio.charset.StandardCharsets;

/** Stable, unmangled JNI names for the two process-wide UCI shims. */
final class StockfishNative {
    static final boolean available;
    static {
        boolean loaded;
        try { System.loadLibrary("acas_sf_bridge"); loaded = true; }
        catch (LinkageError e) { loaded = false; }
        available = loaded;
    }
    static native int init(boolean lite);
    static native int run(boolean lite);
    static native boolean write(boolean lite, String line);
    private static native byte[] readBytes(boolean lite);

    /**
     * Decodes raw engine output bytes via Java's lenient UTF-8 decoder instead of JNI
     * `NewStringUTF`, avoiding fatal ART aborts on non-Modified-UTF-8 bytes.
     */
    static String read(boolean lite) {
        byte[] raw = readBytes(lite);
        return raw != null ? new String(raw, StandardCharsets.UTF_8) : null;
    }

    private StockfishNative() {}
}
