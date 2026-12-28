# Keep kotlinx.serialization generated serializers for workflow JSON config.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.autoflow.assistant.data.model.**$$serializer { *; }
-keepclassmembers class com.autoflow.assistant.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.autoflow.assistant.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
