# Keep kotlinx.serialization models & companion serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.morphling0717.canto.remote.core.model.**$$serializer { *; }
-keepclassmembers class io.github.morphling0717.canto.remote.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.morphling0717.canto.remote.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# OkHttp & Coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
