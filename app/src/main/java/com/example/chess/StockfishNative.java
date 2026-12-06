package com.example.chess;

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
    static native String read(boolean lite);
    private StockfishNative() {}
}
