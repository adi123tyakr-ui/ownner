# JNI entry points
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.jarvisx.ai.LlamaNative { *; }
# SQLCipher
-keep class net.zetetic.** { *; }
# Ktor / Netty-free CIO
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keep,includedescriptorclasses class com.jarvisx.**$$serializer { *; }
-keepclassmembers class com.jarvisx.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }
-keep interface com.jarvisx.ai.TokenCallback { *; }
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
