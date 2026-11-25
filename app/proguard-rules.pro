# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Preserve Android TextToSpeech, SpeechRecognizer, and AudioFocus callbacks in Release APKs
-keep class android.speech.tts.** { *; }
-keep class android.speech.** { *; }
-keep class com.example.domain.voice.** { *; }

# Preserve Sherpa-ONNX native JNI classes and callbacks in Release APKs
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Preserve AI structured models and Room entities for serialization and Firebase AI Logic
-keep class com.example.data.ai.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.example.data.remote.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod

