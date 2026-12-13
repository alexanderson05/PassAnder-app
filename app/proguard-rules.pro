# PassAnder Release R8 / ProGuard Configuration

-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Kotlinx Serialization (Navigation Compose @Serializable routes + encrypted vault models)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.crypto.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.domain.model.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.ui.navigation.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}

# Moshi Codegen Adapters (@JsonClass(generateAdapter = true))
-keepclassmembers class * implements com.squareup.moshi.JsonAdapter {
    <init>(com.squareup.moshi.Moshi);
}
-keepclassmembers @com.squareup.moshi.JsonClass class * {
    *;
}
-keep class com.example.data.remote.**JsonAdapter { *; }

# Retrofit & OkHttp
-keepattributes Exceptions,Signature,InnerClasses,EnclosingMethod
-keep interface com.example.data.remote.PassAnderApiService { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
-keep class * extends com.google.firebase.messaging.FirebaseMessagingService { *; }

# BouncyCastle (Argon2id + X25519)
-keep class org.bouncycastle.crypto.generators.Argon2BytesGenerator { *; }
-keep class org.bouncycastle.crypto.params.Argon2Parameters** { *; }
-keep class org.bouncycastle.crypto.agreement.X25519Agreement { *; }
-keep class org.bouncycastle.crypto.generators.X25519KeyPairGenerator { *; }
-keep class org.bouncycastle.crypto.params.X25519** { *; }
-dontwarn org.bouncycastle.**

# ZXing & CameraX
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
