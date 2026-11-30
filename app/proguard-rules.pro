# kotlinx.serialization: keep generated serializers for catalog models.
-keepclassmembers class games.androidports.core.** { *** Companion; }
-keepclasseswithmembers class games.androidports.core.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class games.androidports.core.**$$serializer { *; }
