# ScholarAI Production R8 / ProGuard Rules
# Preserves Firebase, Firestore, Gemini AI Logic, Credential Manager, Room, WorkManager,
# PDFBox-Android, Coroutines, and Android TTS/SpeechRecognizer under full R8 minification.

-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault

# Preserve Android TextToSpeech, SpeechRecognizer, and AudioFocus callbacks in Release APKs
-keep class android.speech.tts.** { *; }
-keep class android.speech.** { *; }
-keep class com.example.domain.voice.** { *; }

# Preserve AI structured models, Room entities/DAOs, backup DTOs, update manifests, and PDF/domain models
-keep class com.example.BuildConfig { *; }
-keep class com.example.data.ai.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.example.data.remote.** { *; }
-keep class com.example.data.backup.** { *; }
-keep class com.example.data.update.UpdateManifest { *; }
-keep class com.example.domain.pdf.** { *; }
-keep class com.example.domain.office.** { *; }
-keep class com.example.domain.intelligence.** { *; }

# Keep Chromium WebView @JavascriptInterface bridges used by WPS-grade Office viewers
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.ui.components.office.** { *; }

# Firebase Firestore / Auth / App Check / reCAPTCHA Enterprise / AI Logic (reflection & serialization safety)
-keepattributes *Annotation*
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.android.recaptcha.**
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class androidx.credentials.** { *; }
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}

# AndroidX Room generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }

# AndroidX WorkManager workers (reflection instantiation)
-keep public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# PDFBox-Android & optional crypto/awt references
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Kotlin Coroutines & Metadata
-keepclassmembers class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-dontwarn kotlinx.coroutines.**

-keep class com.k2fsa.sherpa.onnx.** { *; }
