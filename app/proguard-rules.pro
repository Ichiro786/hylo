# Keep kotlinx.serialization generated serializers and Companion metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class us.snakepit.hylo.**$$serializer { *; }
-keepclassmembers class us.snakepit.hylo.** {
    *** Companion;
}
-keepclasseswithmembers class us.snakepit.hylo.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class us.snakepit.hylo.** implements kotlinx.serialization.KSerializer { *; }
