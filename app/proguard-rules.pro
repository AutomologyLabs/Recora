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
-keep class com.recora.app.ai.dto.** { *; }

# Backup manifest and widget payloads are serialized with Gson; their
# field names are part of the on-disk format and must survive R8.
-keep class com.recora.app.data.repository.BackupManifest { *; }
-keep class com.recora.app.ui.widget.WidgetMemoryItem { *; }

# Gson reads generic signatures for TypeToken-based (de)serialization
-keepattributes Signature, InnerClasses, EnclosingMethod

# Keep room master table integrity through migrations
-keep class androidx.room.RoomDatabase { *; }

# Optional Markwon decoders (SVG/GIF plugins are not bundled)
-dontwarn com.caverock.androidsvg.SVG
-dontwarn com.caverock.androidsvg.SVGParseException
-dontwarn pl.droidsonroids.gif.GifDrawable

# MediaPipe references newer protobuf internals it does not use at runtime
-dontwarn com.google.protobuf.Internal$ProtoMethodMayReturnNull
-dontwarn com.google.protobuf.Internal$ProtoNonnullApi
-dontwarn com.google.protobuf.ProtoField
-dontwarn com.google.protobuf.ProtoPresenceBits
-dontwarn com.google.protobuf.ProtoPresenceCheckedField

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
