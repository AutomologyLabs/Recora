
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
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

// Bundled on-device AI models. The binaries are fetched at build time from
// their upstream publishers into an assets source dir, so the APK ships them
// (offline AI works with zero downloads) while git stays free of 140MB+ blobs
// that would exceed GitHub's 100MB file limit anyway.
val bundledModelsDir = layout.buildDirectory.dir("bundled-models").get().asFile
val bundledModels: List<Triple<String, String, String>> = listOf(
    // name toTriple: (relative asset path, source URL, sha256)
    Triple(
        "models/qwen3-0.6b-wi4b32.litertlm",
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        "03e7da1eb1108b50dffaa9bb52cc7bcbad2eb0c66ca990267f480c1e545d2856"
    ),
    Triple(
        "models/vosk-small-en-us-0.15.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
    ),
    Triple(
        "models/vosk-small-hi-0.22.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48"
    )
)

val downloadBundledModels by tasks.registering {
    description = "Fetches the APK-bundled on-device AI models, verified by SHA-256."
    outputs.files(bundledModels.map { File(bundledModelsDir, it.first) })

    doLast {
        // Never let a stale .part from an interrupted build become an asset.
        bundledModelsDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".part") }
            .forEach { it.delete() }

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { b -> "%02x".format(b) }
        }

        bundledModels.forEach { (assetPath, url, sha256) ->
            val target = File(bundledModelsDir, assetPath)
            if (target.exists() && target.length() > 0 && sha256(target) == sha256) {
                return@forEach
            }
            if (target.exists()) target.delete()
            target.parentFile.mkdirs()
            val partial = File(target.parentFile, target.name + ".part")
            logger.lifecycle("Bundled model: downloading ${File(assetPath).name}")
            try {
                val connection = URI(url).toURL().openConnection() as HttpURLConnection
                connection.instanceFollowRedirects = true
                if (connection.responseCode !in 200..299) {
                    throw GradleException(
                        "Bundled model fetch failed for $assetPath (HTTP ${connection.responseCode})"
                    )
                }
                // Redirects must never downgrade the transport.
                if (!connection.url.protocol.equals("https", ignoreCase = true)) {
                    throw GradleException("Bundled model fetch must use HTTPS: $url")
                }
                connection.inputStream.use { input ->
                    partial.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
                partial.delete()
                throw e
            }
            val actual = sha256(partial)
            if (actual != sha256) {
                partial.delete()
                throw GradleException("Bundled model integrity check failed for $assetPath (got $actual)")
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) {
                partial.delete()
                throw GradleException("Could not finalize bundled model $assetPath")
            }
        }

        // Sweep any model left by an older bundle definition so stale
        // artifacts never ship inside the APK.
        val expected = bundledModels.map { it.first }.toSet()
        File(bundledModelsDir, "models").listFiles()?.forEach { file ->
            if (file.isFile && "models/${file.name}" !in expected) {
                logger.lifecycle("Bundled model: removing stale ${file.name}")
                file.delete()
            }
        }
    }
}

android {
    namespace = "com.recora.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.recora.app"
        minSdk = 35
        targetSdk = 36
        versionCode = 16
        versionName = "0.8.6"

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
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    sourceSets {
        getByName("main").assets.srcDir(bundledModelsDir)
        // qa inherits release-only resources like the network security config
        getByName("qa").res.srcDir("src/release/res")
        getByName("test").resources.srcDir("$projectDir/schemas")
        getByName("test").resources.srcDir(rootProject.file("docs/benchmark"))
    }
}

// Asset merging must have the bundled models on disk before it runs.
tasks.named("preBuild") { dependsOn(downloadBundledModels) }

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
}
