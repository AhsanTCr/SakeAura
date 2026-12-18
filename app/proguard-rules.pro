-keepattributes SourceFile,LineNumberTable
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }
-keep class com.example.updater.ApkInstallResultReceiver { *; }
-keep class com.example.data.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-dontwarn org.mozilla.geckoview.**
-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Firebase Firestore / Auth / Credential Manager / Google Sign-In
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.example.auth.** { *; }
-keep class com.example.data.Cloud* { *; }
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.ServerTimestamp *;
    @com.google.firebase.firestore.PropertyName *;
}
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.gms.**
-dontwarn io.grpc.**
-dontwarn java.beans.**
