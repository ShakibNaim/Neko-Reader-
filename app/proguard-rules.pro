# Keep Kotlin metadata and coroutines internals needed by R8
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}

# Apache Commons Compress & XZ (CB7 / 7Z)
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-keep class org.tukaani.xz.** { *; }

# Junrar (CBR / RAR4)
-dontwarn com.github.junrar.**
-dontwarn org.slf4j.**
-keep class com.github.junrar.** { *; }

# Coil
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class coil.** { *; }

# DataStore
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Preserve line numbers for debugging
-keepattributes SourceFile,LineNumberTable
