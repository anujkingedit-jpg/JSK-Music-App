# kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class app.jskmusic.data.** {
    *** Companion;
}
-keepclasseswithmembers class app.jskmusic.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.jskmusic.data.**$$serializer { *; }

# OkHttp / Media3
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**

# ---------------------------------------------------------------------------
# Keep the names of OUR code.
#
# The minified release build rewrites app classes to letters (Motion.kt became
# "E1.z"), which turns a crash report into unreadable frames. Obfuscating our own
# ~150 KB of Kotlin buys nothing — it makes bugs slower to fix. Libraries stay
# obfuscated; the app's own classes keep their names.
-keepnames class app.jskmusic.** { *; }
-keepnames interface app.jskmusic.** { *; }
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
