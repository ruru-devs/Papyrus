-keep class com.papyrus.desktop.MainKt { *; }
-keepclassmembers class com.papyrus.desktop.** { *; }

# Keep kotlinx.serialization
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.papyrus.desktop.**$$serializer { *; }
-keepclassmembers class com.papyrus.desktop.** {
    *** Companion;
}

# Keep kotlinx.coroutines intact (prevents VerifyError)
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Keep SQLite JDBC driver & native loader
-keep class org.sqlite.** { *; }
-dontwarn org.sqlite.**

# Keep PDFBox & OkHttp
-keep class org.apache.pdfbox.** { *; }
-dontwarn org.apache.pdfbox.**
-dontwarn org.apache.commons.logging.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn java.lang.invoke.**
