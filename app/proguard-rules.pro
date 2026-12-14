# SolSeek Pulse R8 / ProGuard Keep Rules (AGP 9.3+ Full Mode safe)
-keepattributes SourceFile,LineNumberTable

# Keep AndroidX WorkManager, Startup Initializer, Room & SQLite reflection classes
-keep class com.solseek_probe.PulseAlertWorker { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.** { *; }
-keep class androidx.startup.** { *; }
-keep class * extends androidx.startup.Initializer { *; }
-keep class androidx.room.** { *; }
-keep class androidx.sqlite.** { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }

# Keep Solana Mobile Seeker Connect / MWA classes
-keep class com.solanamobile.** { *; }
-keep class com.funkatronics.** { *; }
