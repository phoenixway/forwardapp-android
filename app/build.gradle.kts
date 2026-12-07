import org.gradle.api.tasks.testing.Test
import java.time.Instant
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kotlin.serialization)
    id("kotlin-parcelize")

    alias(libs.plugins.google.services.plugin) apply false
    alias(libs.plugins.firebase.crashlytics.plugin) apply false

    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
}

val signingProps = Properties()
val signingPropsFile = rootProject.file("signing.properties")
val googleServicesFile = file("google-services.json")
val abiFilterOverride =
    providers.gradleProperty("abiFilter").orNull
        ?.split(',')
        ?.map(String::trim)
        ?.filter(String::isNotBlank)
        ?.distinct()

abstract class BuildClock : ValueSource<Long, ValueSourceParameters.None> {
    override fun obtain(): Long = Instant.now().epochSecond
}

val buildEpochSeconds = providers.gradleProperty("buildEpochSeconds").map { it.toLong() }
    .orElse(providers.of(BuildClock::class) {})
val distributionVersionCode = providers.gradleProperty("distributionVersionCode").map { it.toLong() }
    .orElse(buildEpochSeconds.map { it - Instant.parse("2025-01-01T00:00:00Z").epochSecond })
    .get()
val lastWorkflowVersionCode = 592L
require(distributionVersionCode in (lastWorkflowVersionCode + 1)..2_100_000_000L) {
    "Build version code $distributionVersionCode must exceed $lastWorkflowVersionCode and fit the Android versionCode range."
}

if (signingPropsFile.exists()) {
    signingPropsFile.inputStream().use { signingProps.load(it) }
}

if (googleServicesFile.exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
} else {
    logger.warn("⚠ google-services.json is missing. Firebase services configuration is disabled for local build.")
    logger.warn("⚠ Crashlytics Gradle plugin is disabled because google-services.json is missing.")
}

if (!googleServicesFile.exists()) {
    tasks.configureEach {
        if (name.startsWith("uploadCrashlyticsMappingFile")) {
            enabled = false
        }
    }
}

android {
    namespace = "com.romankozak.forwardappmobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.romankozak.forwardappmobile"
        minSdk = 29
        targetSdk = 35
        versionCode = distributionVersionCode.toInt()
        versionName = "4.0.1.$distributionVersionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions.unitTests.isIncludeAndroidResources = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (signingProps.isNotEmpty()) {
                val storeFilePath = signingProps.getProperty("storeFile")
                require(!storeFilePath.isNullOrBlank()) {
                    "storeFile is missing in signing.properties"
                }

                storeFile = file(storeFilePath)
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["peerBuildType"] = "debug"
            buildConfigField("boolean", "SYNC_ENABLED", "false")
        }

        create("local") {
            initWith(getByName("release"))
            applicationIdSuffix = null
            manifestPlaceholders["peerBuildType"] = "local"
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            buildConfigField("boolean", "SYNC_ENABLED", "false")

            if (signingProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }

            matchingFallbacks += listOf("release")
        }

        release {
            isMinifyEnabled = true
            manifestPlaceholders["peerBuildType"] = "release"
            buildConfigField("boolean", "SYNC_ENABLED", "false")
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )

            if (signingProps.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn("⚠ RELEASE build is UNSIGNED (no signing.properties)")
            }
        }
    }

    // Temporary explicit device-cutover harness.
    // Keeps instrumentation on the debuggable production-package build type.
    // Remove after the one-shot System Workspace ownership cutover is verified.
    testBuildType = "local"

    flavorDimensions += "env"
    productFlavors {
        create("prod") {
            dimension = "env"
            manifestPlaceholders["peerFlavor"] = "prod"
            isDefault = true
            buildConfigField("Boolean", "IS_EXPERIMENTAL_BUILD", "false")
        }
        create("exp") {
            dimension = "env"
            manifestPlaceholders["peerFlavor"] = "exp"
            versionNameSuffix = "-exp"
            buildConfigField("Boolean", "IS_EXPERIMENTAL_BUILD", "true")
        }
    }

    // Deliberately isolate the historical src/androidTest tree, which contains
    // unrelated stale instrumentation tests. Re-enable it only after those tests
    // are reconciled explicitly.
    sourceSets {
        getByName("androidTest") {
            java.setSrcDirs(listOf("src/isolatedAndroidTest/java"))
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*(abiFilterOverride ?: listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")).toTypedArray())
            isUniversalApk = abiFilterOverride == null
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,INDEX.LIST,io.netty.versions.properties}"
            excludes += "/META-INF/LICENSE.md"
            excludes += "/META-INF/LICENSE-notice.md"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        allWarningsAsErrors.set(false)
        freeCompilerArgs.addAll(
            "-Xjsr305=strict",
            "-Xskip-prerelease-check",
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperties.put("mockk.mock-maker-inline", "true")
}

tasks.register("syncContractTest") {
    description = "Runs sync contract tests (Android<->Desktop roundtrip) via prodDebug unit tests"
    group = "verification"
    dependsOn("testProdDebugUnitTest")
}

val strictQuality = providers.gradleProperty("strictQuality").map(String::toBoolean).orElse(false)

detekt {
    buildUponDefaultConfig = true
    allRules = false
    ignoreFailures = !strictQuality.get()
}

ktlint {
    android.set(true)
    ignoreFailures.set(!strictQuality.get())
}

dependencies {
    // AndroidX Core & Lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)

    // Compose BOM
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.remote.config)
    implementation(libs.firebase.installations)
    implementation(libs.play.services.auth)

    // Основні Compose бібліотеки
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.zxing.android.embedded)

    // Compose Foundation та Animation
    implementation(libs.compose.foundation)
    implementation(libs.compose.foundation.layout)
    implementation(libs.compose.animation.core)
    implementation(libs.compose.animation)

    // Lifecycle для Compose
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.compiler)

    // Ktor (Server & Client)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation("io.ktor:ktor-server-cio-jvm:2.3.12")
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.gson)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)

    // Logging
    implementation(libs.kotlin.logging.jvm)
    implementation(libs.slf4j.android)

    // Other Libraries
    implementation("org.luaj:luaj-jse:3.0.1")
    implementation(libs.google.gson)
    implementation(libs.compose.dnd)
    implementation(libs.androidx.work.runtime)
    implementation(project(":shared-application"))
    implementation(project(":shared-contracts"))
    implementation(project(":shared-domain"))
    implementation(project(":shared-core-data-models"))
    implementation(project(":shared-core-domain"))
    implementation(project(":core-data-models"))
    implementation(project(":core-data-interfaces"))

    // Testing
    testImplementation(libs.junit)
    testImplementation("io.ktor:ktor-client-mock:2.3.12")
    testImplementation("io.ktor:ktor-server-test-host:2.3.12")
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.androidx.espresso.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("org.junit.vintage:junit-vintage-engine:5.10.2")
    testImplementation("androidx.test:core:1.5.0")
    testImplementation("org.robolectric:robolectric:4.11.1")
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    testImplementation("org.mockito.kotlin:mockito-kotlin:4.0.0")
    androidTestImplementation("org.mockito.kotlin:mockito-kotlin:4.0.0")
    testImplementation("io.mockk:mockk:1.13.10")
    androidTestImplementation("io.mockk:mockk-android:1.13.10")
    testImplementation("com.google.truth:truth:1.1.3")

    // Additional libraries
    implementation(libs.accompanist.flowlayout)
    implementation(libs.reorderable)
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.compose.material3:material3-window-size-class:1.1.1")
    implementation(libs.timber)

    // OkHttp
    //
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Retrofit
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.jakewharton.retrofit:retrofit2-kotlinx-serialization-converter:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jmdns:jmdns:3.5.9")

    // Jetpack DataStore / Runtime
    implementation("androidx.compose.runtime:runtime-livedata")

    // AI & ONNX
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")
    implementation("ai.djl.huggingface:tokenizers:0.27.0")
    implementation("org.slf4j:slf4j-nop:2.0.13")
    implementation("com.google.mlkit:translate:17.0.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Security & Auth
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.credentials:credentials:1.2.2")
    implementation("androidx.credentials:credentials-play-services-auth:1.2.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.android.gms:play-services-base:18.2.0")
    implementation("com.google.android.gms:play-services-fido:20.1.0")

    implementation("com.google.accompanist:accompanist-systemuicontroller:0.32.0")

    implementation(project(":sync"))
}
