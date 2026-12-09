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

# Keep all data model classes used by Room from being obfuscated.
-keep class com.romankozak.forwardappmobile.data.database.models.** { *; }

# Immutable assessment JSON is durable canonical data, not a build-local JVM format.
# Writers use Gson reflection: preserve these exact field/enum names across release builds.
-keep class com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationAssessment { *; }
-keep class com.romankozak.forwardappmobile.shared.core.models.orientation.AxisAssessment { *; }
-keep class com.romankozak.forwardappmobile.shared.core.models.orientation.ValueProvenance { *; }
-keep class com.romankozak.forwardappmobile.shared.core.models.orientation.ValueOrigin { *; }
-keep class com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationEvaluationState { *; }

# Full backup is a durable JSON wire format. Gson needs both field names and
# generic element types after R8, including nested hierarchy and theme lists.
-keepattributes Signature,RuntimeVisibleAnnotations
-keep class com.romankozak.forwardappmobile.core.data.models.sync.** { *; }
-keep class com.romankozak.forwardappmobile.core.data.models.entities.** { *; }
-keep class com.romankozak.forwardappmobile.shared.core.models.PlanningCommitmentRelationRecord { *; }

# Diagnostic report storage and transport are read through Gson, including
# fields such as formatVersion that release bytecode may otherwise fold away.
-keep class com.romankozak.forwardappmobile.features.sync.SyncDiagnosticsDump { *; }
-keep class com.romankozak.forwardappmobile.features.sync.WifiSyncEvent { *; }
-keep class com.romankozak.forwardappmobile.features.sync.WifiSyncStageMark { *; }

# Hilt / Dagger generated code (aggregators, components, sentinels).
-keep class dagger.hilt.internal.aggregatedroot.codegen.** { *; }
-keep class dagger.hilt.internal.processedrootsentinel.codegen.** { *; }
-keep class * implements dagger.hilt.internal.GeneratedComponent { *; }
-keep class * extends dagger.hilt.internal.GeneratedComponentManager { *; }
-keep class dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# Kotlinx Serialization: keep generated serializers and metadata.
-keepclassmembers class kotlinx.serialization.** { *; }
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# Retrofit/OkHttp: keep service interfaces and avoid warnings from optional deps.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
-dontwarn reactor.blockhound.integration.BlockHoundIntegration
-dontwarn javax.script.**
-keep class retrofit2.** { *; }
-keep class com.romankozak.forwardappmobile.**Service { *; }

# LuaJ: keep libs (bit32 and friends) to avoid reflection instantiation issues after shrinking.
-keep class org.luaj.vm2.lib.** { *; }
