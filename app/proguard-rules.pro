# Shizuku starts the shell service by class name in a separate process.
-keep class io.github.circuitvortex.nestwarden.core.shell.ShellService { *; }
-keep class io.github.circuitvortex.nestwarden.IShellService { *; }
-keep class io.github.circuitvortex.nestwarden.IShellService$* { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class io.github.circuitvortex.nestwarden.**$$serializer { *; }
-keepclassmembers class io.github.circuitvortex.nestwarden.** { *** Companion; }
-keepclasseswithmembers class io.github.circuitvortex.nestwarden.** { kotlinx.serialization.KSerializer serializer(...); }

# Shizuku.newProcess is private since API 13 and called by reflection (fallback when the user service
# cannot start), so R8 must keep it and the process class it returns.
-keep class rikka.shizuku.Shizuku { *; }
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }
