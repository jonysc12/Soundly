# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Strip verbose/debug logs in release builds (keeps Log.w and Log.e for diagnostics)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Preserve original source filenames and line numbers for CrashActivity stack traces
-keepattributes SourceFile,LineNumberTable

# Native JNI bridges (C/C++ DSP, EQ, Crossmix, and Vocal Separation)
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.soundly.player.vocal.VinnetNative { *; }
-keep class com.soundly.player.eq.EqualizerNative { *; }
-keep class com.soundly.player.eq.EqualizerNative$Companion { *; }
-keep class com.soundly.player.crossmix.CrossmixNative { *; }
-keep class com.soundly.player.crossmix.CrossmixNative$Companion { *; }

# ONNX Runtime constructs TensorInfo, OnnxTensor, and OrtException from JNI
# (GetMethodID + NewObject). Those constructors have no Java callers, so R8
# removes them and OrtSession.run aborts with "mid == null".
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Room (Database & generated *_Impl loaded reflectively by Room.getGeneratedImplementation)
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.soundly.data.local.*_Impl { <init>(); }
-dontwarn androidx.room.paging.**

# WebView JavaScript bridges
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# NewPipeExtractor
-keep class org.schabi.newpipe.extractor.** { *; }
-keep interface org.schabi.newpipe.extractor.** { *; }
-keep class * extends org.schabi.newpipe.extractor.StreamingService { *; }
-keep class * extends org.schabi.newpipe.extractor.Extractor { *; }
-keep class com.grack.nanojson.** { *; }
-dontwarn org.schabi.newpipe.extractor.**
-dontwarn com.grack.nanojson.**

# youtubedl-android & embedded Python assets
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**
-keep class com.srplab.** { *; }
-dontwarn com.srplab.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**

# Jaudiotagger
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# Missing desktop/JDK classes detected by R8
-dontwarn java.awt.**
-dontwarn java.beans.**
-dontwarn javax.imageio.**
-dontwarn javax.script.**
-dontwarn javax.swing.**
-dontwarn jdk.dynalink.**
-dontwarn kotlin.uuid.**
-dontwarn org.tukaani.xz.**

# ML Kit GenAI (Gemini Nano y la voz de Soundly)
-keep class com.google.mlkit.genai.** { *; }
-dontwarn com.google.mlkit.genai.**
# ML Kit crea sus piezas por nombre, con el constructor vacio. La regla que trae firebase-components conserva
# la clase pero no el constructor, y sin el todo lo de GenAI falla con NullPointerException solo en release.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
# La voz habla con la app de Google mediante su propia copia de gRPC, que tambien busca clases por nombre.
-keep class com.google.android.gms.internal.mlkit_genai_text_to_speech.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_prompt.** { *; }
