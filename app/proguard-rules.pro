# Keep kotlinx.serialization generated serializers for protocol models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.multiagenttool.android.protocol.**$$serializer { *; }
-keepclassmembers class com.multiagenttool.android.protocol.** {
    *** Companion;
}
-keepclasseswithmembers class com.multiagenttool.android.protocol.** {
    kotlinx.serialization.KSerializer serializer(...);
}
