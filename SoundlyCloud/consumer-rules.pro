# Consumer ProGuard / R8 rules exported by :SoundlyCloud to :app.

# NewPipeExtractor (service discovery & Mozilla Rhino / nanojson)
-keep class org.schabi.newpipe.extractor.** { *; }
-keep interface org.schabi.newpipe.extractor.** { *; }
-keep class * extends org.schabi.newpipe.extractor.StreamingService { *; }
-keep class * extends org.schabi.newpipe.extractor.Extractor { *; }
-keep class com.grack.nanojson.** { *; }
-dontwarn org.schabi.newpipe.extractor.**
-dontwarn com.grack.nanojson.**

# youtubedl-android, embedded Python runtime, and Apache Commons Compress
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep class com.yausername.** { *; }
-dontwarn com.yausername.**
-keep class com.srplab.** { *; }
-dontwarn com.srplab.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**

# Jaudiotagger (reflective tag/codec instantiation)
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# WebView JavaScript bridge used for YouTube PO token minting
-keepclassmembers class com.soundly.cloud.potoken.PoTokenWebView {
    @android.webkit.JavascriptInterface <methods>;
}

# Desktop/optional classes referenced by JVM dependencies in SoundlyCloud
-dontwarn java.awt.**
-dontwarn java.beans.**
-dontwarn javax.imageio.**
-dontwarn javax.script.**
-dontwarn javax.swing.**
-dontwarn jdk.dynalink.**
-dontwarn org.tukaani.xz.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
