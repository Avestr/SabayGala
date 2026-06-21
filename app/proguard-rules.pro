# Firebase Realtime Database needs to keep the model classes to map JSON fields to class properties
-keep class com.sabaygala.app.models.** { *; }
-keep class com.sabaygala.app.data.** { *; }

# Keep specific attributes for Firebase and Room
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses

# Keep the No-Arg constructor for Firebase
-keepclassmembers class com.sabaygala.app.models.** {
    public <init>(...);
}

# Room specific rules
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
