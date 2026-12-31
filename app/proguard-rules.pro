# Readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# MediaPipe calls Java from native code and reads its protos by reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
# The logger inside MediaPipe finds its caller by class name on the stack.
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
# Annotation processors that MediaPipe references but never uses at run time.
-dontwarn javax.lang.model.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**

# Google sign-in through Credential Manager is found by name.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# A lesson in progress is saved with Java serialization.
-keepclassmembers class com.example.lsmovil.domain.** implements java.io.Serializable {
    static final long serialVersionUID;
    <fields>;
}

# Filament calls Java from native code: finished buffers, fields of its options and its own exceptions.
-keep class com.google.android.filament.** { *; }
