
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// Load local.properties
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}

android {
    namespace = "com.recora.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.recora.app"
        minSdk = 35
        targetSdk = 36
        versionCode = 17
        versionName = "0.8.7"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = file("release-key.jks")
            storePassword = localProperties.getProperty("storePassword")
            keyAlias = localProperties.getProperty("keyAlias")
            keyPassword = localProperties.getProperty("keyPassword")
        }
    }

    packaging {
        resources {
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/DEPENDENCIES"
        }
    }

    // One ABI per APK keeps downloads around a third of the universal size
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        // Hardware QA: release-signed so it installs over the release build
        // without wiping data, debuggable and unminified so logcat works.
        create("qa") {
            initWith(getByName("release"))
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
        }
        debug {
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // No desugaring: minSdk 35 has every JDK API the app uses natively.
    }
    kotlinOptions {
        jvmTarget = "17"
        javaParameters = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Instrumented tests run against the release-signed qa build, so they
    // install over the release build without wiping the user's data.
    testBuildType = "qa"

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    sourceSets {
        // qa inherits release-only resources like the network security config
        getByName("qa").res.srcDir("src/release/res")
        getByName("test").resources.srcDir("$projectDir/schemas")
        getByName("test").resources.srcDir(rootProject.file("docs/benchmark"))
    }
}

// Asset merging must have the bundled models on disk before it runs.

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

configurations.all {
    exclude(group = "org.jetbrains", module = "annotations-java5")
    exclude(group = "com.google.protobuf", module = "protobuf-javalite")
    resolutionStrategy.eachDependency {
        if (requested.group == "com.squareup.okhttp3") {
            useVersion("4.12.0")
        }
        if (requested.group == "com.google.protobuf") {
            useVersion("3.25.8")
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.security.crypto)
    
    // Glance Widget
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // Networking
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.okhttp.sse)
    implementation(libs.litertlm.android)
    implementation(libs.mediapipe.tasks.text)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.mlkit.image.labeling)
    implementation(libs.vosk.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Gemini
    implementation(libs.google.genai)

    // Gson
    implementation(libs.gson)
    implementation(platform(libs.jackson.bom))

    // Groq SDK
    // Groq SDK
    implementation(libs.groq.sdk) {
        exclude(group = "org.jetbrains.kotlin")
    }

    // Coil
    implementation(libs.coil.compose)

    // EXIF GPS lookup for capture metadata tags
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // Accompanist Flow Layouts
    implementation("com.google.accompanist:accompanist-flowlayout:0.32.0")

    // Markwon for Markdown rendering
    implementation("io.noties.markwon:core:4.6.2") {
        exclude(group = "org.jetbrains", module = "annotations-java5")
    }
    implementation("io.noties.markwon:image:4.6.2")
    implementation("io.noties.markwon:syntax-highlight:4.6.2")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.0.0")

    // Jsoup for URL metadata extraction
    implementation(libs.jsoup)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx)

    // Hilt WorkManager
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.uiautomator)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    // The qa variant is release signed and gets instrumented tests, so it
    // needs the same test activity manifest as the debug build.
    add("qaImplementation", libs.androidx.ui.test.manifest)
    add("qaImplementation", libs.androidx.ui.tooling)
}
