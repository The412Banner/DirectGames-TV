-dontobfuscate
# Both are looked up by name from C.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
-keep class com.directgames.retro.Retro { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.objectweb.asm.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.apache.commons.lang3.**
