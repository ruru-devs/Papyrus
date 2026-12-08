# Papyrus ProGuard rules
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-dontwarn com.gemalto.jp2.JP2Decoder
