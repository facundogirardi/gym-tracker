# Modelos serializados con kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class ar.facundogirardi.gymtracker.data.**$$serializer { *; }
-keepclassmembers class ar.facundogirardi.gymtracker.data.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
