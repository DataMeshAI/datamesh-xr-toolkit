# JNA binds Vosk's native functions by reflection: keep JNA and the Vosk classes and members it maps.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
