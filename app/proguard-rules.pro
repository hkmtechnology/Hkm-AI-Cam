-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

-keep class com.hkmtech.luminaaicam.model.** { *; }
-keepclassmembers class com.hkmtech.luminaaicam.camera.** { *; }
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**
-dontwarn com.google.android.gms.**
-dontwarn org.codehaus.mojo.**
-dontwarn java.lang.invoke.StringConcatFactory
