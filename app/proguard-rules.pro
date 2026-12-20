# Keep classes that are referenced from AndroidManifest.xml and by the accessibility service.
-keep class com.example.miniapplock.MainActivity { *; }
-keep class com.example.miniapplock.PinActivity { *; }
-keep class com.example.miniapplock.LockAccessibilityService { *; }

# Kotlin runtime classes may be referenced reflectively.
-dontwarn kotlin.**
