# Winlator Prism Release R8 Rules
# Strategy: aggressively strip unused library bytecode (e.g. 11,000+ unused
# androidx.compose.material.icons.* classes and unused crypto/utility classes)
# while preserving readable stack traces and 100% JNI / reflection safety.

-dontobfuscate
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# Keep all application & module classes/members intact for prebuilt native JNI callbacks
# (libludashisteam.so, libludashix11.so, libwinlator.so, libgpuusage.so, etc.),
# Gson/Retrofit serialization models, and Android Fragment/View inflation.
-keep class com.winlator.** { *; }
-keep interface com.winlator.** { *; }

# Keep native JNI bindings for Zstd and Unix sockets.
-keep class com.github.luben.zstd.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Retrofit / Gson / OkHttp reflection safety
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking class retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Glide generated modules
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule {
    <init>(...);
}
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
    **[] $VALUES;
    public *;
}

# Suppress benign warnings for optional desktop-JVM / alternative-TLS references in deps
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.conscrypt.**
-dontwarn org.newsclub.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn javax.naming.**
-dontwarn javax.annotation.**
-dontwarn java.lang.management.**
-dontwarn java.lang.invoke.StringConcatFactory
-dontwarn sun.misc.Unsafe
-dontwarn kotlin.jvm.internal.**
