# Strip log calls from release builds so content never reaches logcat
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# Keep entities for Room reflection and Gson deserialization
-keep class com.recora.app.data.local.entity.** { *; }
-keep class com.recora.app.data.local.model.** { *; }
-keep class com.recora.app.data.remote.dto.** { *; }
-keep class com.recora.app.data.remote.github.** { *; }

# Backup manifest and widget payloads are serialized with Gson; their
# field names are part of the on-disk format and must survive R8.
-keep class com.recora.app.data.repository.BackupManifest { *; }
-keep class com.recora.app.ui.widget.WidgetMemoryItem { *; }

# Gemini automatic function calling reflects over ChatTools method
# parameter names; keep the attribute and the class through minification.
-keepattributes MethodParameters
-keep class com.recora.app.data.remote.ChatTools { *; }

# Gson reads generic signatures for TypeToken-based (de)serialization
-keepattributes Signature, InnerClasses, EnclosingMethod

# Groq SDK uses reflection over its model classes
-keep class com.groq.** { *; }

# Keep room master table integrity through migrations
-keep class androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# Optional Markwon decoders (SVG/GIF plugins are not bundled)
-dontwarn com.caverock.androidsvg.SVG
-dontwarn com.caverock.androidsvg.SVGParseException
-dontwarn pl.droidsonroids.gif.GifDrawable

# MediaPipe genai references newer protobuf internals it does not use at runtime
-dontwarn com.google.protobuf.Internal$ProtoMethodMayReturnNull
-dontwarn com.google.protobuf.Internal$ProtoNonnullApi
-dontwarn com.google.protobuf.ProtoField
-dontwarn com.google.protobuf.ProtoPresenceBits
-dontwarn com.google.protobuf.ProtoPresenceCheckedField

# google-genai ships no consumer ProGuard rules and serializes its AutoValue
# request/response types (and even raw java.lang.reflect.Method tool handles)
# through Jackson. R8 class-merging broke Jackson's reflective no-arg
# serializer constructors (ClassSerializer), which crashed every chat request
# in minified builds. Keep both the SDK and Jackson so the wire format and
# reflective instantiation survive.
-keep class com.google.genai.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.google.genai.**
# java.beans is a JVM-only package Jackson optionally references; it does not
# exist on Android and is never loaded at runtime there.
-dontwarn java.beans.**

# google-auth (pulled in by google-genai) logs through SLF4J when it is on the
# classpath and falls back to java.util.logging when it is not, so the missing
# SLF4J classes must not fail the build.
-dontwarn org.slf4j.**

# Vosk speech recognition reaches its native core through JNA reflection
-keep class org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-dontwarn com.sun.jna.**

# LiteRT-LM reaches its Java callback classes through JNI by name; R8 must
# never rename or strip them, or nativeCreateConversation aborts with
# "mid == null" (27 identical release-build crashes seen on an Android 16
# device running the minified v0.8.2 build).
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
