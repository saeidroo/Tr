# Storm Signal R8 / ProGuard Configuration

# Preserve readable stack trace filenames and line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Kotlin metadata and annotations used by Room, Compose, and Coroutines
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Room Database: keep database subclasses, DAOs, and entity constructors/fields
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.stormsignal.app.data.local.** { *; }

# Keep domain models & JSON serializer used for Room persistence and SHA-256 checksums
-keep class com.stormsignal.app.domain.model.** { *; }
-keep class com.stormsignal.app.data.local.ModelJsonSerializer { *; }

# Protect Firebase App Check, Play Integrity, and Firebase AI Logic reflective entry points
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.android.play.core.integrity.** { *; }
-keep class com.google.firebase.ai.** { *; }

# OkHttp / platform optional dependencies warnings suppression (standard)
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
