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
