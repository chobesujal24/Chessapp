# Keep rules prepared for future R8 release minification.
# Release builds currently keep isMinifyEnabled = false until a full release APK
# device test verifies Sherpa-ONNX, Firebase AI, llama.cpp JNI, and Room under R8.

# WebView legacy @JavascriptInterface fallback bridge
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# JNI native entry points (unmangled C symbol names)
-keepclasseswithmembernames class com.example.chess.StockfishNative {
    native <methods>;
}
-keepclasseswithmembernames class com.example.coach.LocalGgufNative {
    native <methods>;
}

# Sherpa-ONNX AAR JNI classes
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep source/line numbers for readable crash reports
-keepattributes SourceFile,LineNumberTable
