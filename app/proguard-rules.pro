# ProGuard / R8 keep rules for Jadoon Studio X

# Keep Media3 / ExoPlayer / Transformer reflection targets
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep AndroidX Compose & Coroutines metadata
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep org.json (used by ProjectCodec, Providers, SpecialistAdapters)
-keep class org.json.** { *; }
-dontwarn org.json.**

# Keep core data models & codecs
-keep class com.jadoonstudio.x.core.** { *; }
-keep class com.jadoonstudio.x.agents.ProviderPreset { *; }
-keep class com.jadoonstudio.x.agents.ProviderKind { *; }
-keep class com.jadoonstudio.x.agents.BillingGroup { *; }
-keep class com.jadoonstudio.x.agents.AgentAccessMode { *; }

# Keep KeyVault crypto entry points
-keep class com.jadoonstudio.x.data.KeyVault { *; }

# Strip verbose debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
