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
