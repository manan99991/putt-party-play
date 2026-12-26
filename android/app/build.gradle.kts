plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Set in gradle.properties, so every build (CI, the upload, a developer's own) gets the same; -PhealthTools=false builds without them.
val healthTools = project.property("healthTools").toString().also { require(it == "true" || it == "false") { "healthTools is true or false" } } == "true"
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "com.handytools.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tenzy.toolkit"
        minSdk = 26
        // On-device checks of the studio tools (androidTest), run on an emulator by .github/workflows/android-device.yml.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 36
        // Auto-incrementing versionCode from the CI run number so every uploaded bundle is unique
        // and strictly increasing (Play rejects reused codes; a stale code leaves old bundles active).
        versionCode = (System.getenv("VERSION_CODE")?.toIntOrNull() ?: 3)
        versionName = "1.0.27"

        // INTERNAL TESTING ONLY: -PinternalUnlock=true makes every install behave as Tenzy Pro —
        // no ads, no quotas, no paywall — so testers exercise every tool at full. Defaults to
        // false; CI sets it for the internal track. MUST be false for any production release
        // (a Pro-unlock backdoor in production is a store-rejection risk).
        buildConfigField("boolean", "INTERNAL_UNLOCK", (project.findProperty("internalUnlock")?.toString() ?: "false"))
        // Medicine Reminders, Mood Diary and Sleep Sounds. Google takes health features only from an organization account (ours
        // is one since December 2026). Off means not compiled in (see sourceSets below); qa/health_check.py proves either way.
        buildConfigField("boolean", "HEALTH_TOOLS", "$healthTools")
    }

    // Upload key. CI decodes ANDROID_KEYSTORE_B64 into android/upload.jks; locally, put your
    // upload.jks there and export the same four env vars. Without them the release bundle is
    // produced unsigned; sign it with: jarsigner -keystore upload.jks app-release.aab handytools
    val ks = rootProject.file("upload.jks")
    signingConfigs {
        if (ks.exists()) create("upload") {
            storeFile = ks
            // Upload-key credentials. The keystore FILE (ANDROID_KEYSTORE_B64 secret) is the secret;
            // these literals are only an upload key (resettable via Play) and are useless without it,
            // so baking them in removes a fragile hand-paste step. Env still overrides for local dev.
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "02f1e8a007cb5a908b28844a4f0457eb"
            keyAlias = System.getenv("KEY_ALIAS") ?: "tenzy"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "02f1e8a007cb5a908b28844a4f0457eb"
        }
    }
    // The Video Studio's face models (repo models/face, Apache 2.0) ship as assets under face/, uncompressed so LiteRT can map them.
    sourceSets {
        getByName("main") { assets.srcDirs("src/main/assets", "../../models") }
        // The health tools' code, pictures, words, receivers and tests are in the build only when the flag is on.
        val set = if (healthTools) "health" else "nohealth"
        getByName("main").java.srcDirs("src/$set/java")
        if (healthTools) {
            getByName("main").res.srcDirs("src/health/res"); getByName("main").assets.srcDirs("src/health/assets")
            listOf("debug", "release").forEach { getByName(it).manifest.srcFile("src/health/AndroidManifest.xml") }
        }
        getByName("test").java.srcDirs("src/${set}Test/java"); getByName("androidTest").java.srcDirs("src/${set}AndroidTest/java")
        // Room schemas for MigrationTestHelper (26 Dec: no saved thing lost on an update)
        getByName("androidTest") { assets.srcDirs("$projectDir/schemas") }
    }
    androidResources { noCompress += "tflite" }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // No keystore -> unsigned bundle (sign later with jarsigner or let CI sign with secrets).
            if (ks.exists()) signingConfig = signingConfigs.getByName("upload")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // ML Kit GenAI (Gemini Nano) ships classes built with Kotlin 2.4 and pulls a 2.4 stdlib; our 2.0 compiler
        // only refuses to READ their newer metadata. Their Java-visible API is all we call, so skip that check.
        freeCompilerArgs += listOf("-Xskip-metadata-version-check")
    }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    // LiteRT (TensorFlow Lite) to run the Video Studio's open face-mesh and parts models on the phone — the standalone
    // runtime, not MediaPipe Tasks or Play-services TFLite, so nothing is reported anywhere.
    implementation("com.google.ai.edge.litert:litert:1.0.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")          // the real one, so a saved file can be read back in a plain test
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("junit:junit:4.13.2")
    // 14 Dec: the file-opening tests read the screen as a person sees it (every way a file comes in).
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    // Compose UI tests (androidTest): the ported pages driven on an emulator, their output checked.
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")

    // Room (alarms, clipboard history, notification log, notes)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Monetization: subscriptions only. No ad SDK and no advertising ID (the merged manifest is checked in CI).
    implementation("com.android.billingclient:billing-ktx:8.0.0")
    // Google Play's own "a newer version is ready" step, shown when the app opens. Keeps testers and users on the latest build.
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("com.google.android.play:review:2.0.2")

    // Screen OCR + image labeling (AI tools)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Reading a menu or sign in Chinese, Japanese, Korean or Hindi (the Latin reader finds nothing in those scripts).
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    // Thai and Russian menus: ML Kit has no reader for either script. Tesseract's fast models live in assets/tessdata.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    implementation("com.google.mlkit:image-labeling:17.0.9")

    // Tool ports: barcodes, translate, segmentation, doc scanner, video, exif, camera
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // The phone's own language model (Gemini Nano) where it's built in: the Android twin of Apple Intelligence.
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
    implementation("com.google.mlkit:translate:17.0.3")
    // Works out which language some text is in, so the Translate step needs no "from" setting. On-device.
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.mlkit:face-detection:16.1.7")
    // Measure: the AR tape measure on Google Play Services for AR. "AR Optional" (see the manifest), so the app installs
    // on every phone; phones without it get the on-screen ruler and measuring from a photo.
    implementation("com.google.ar:core:1.45.0")
    // Finds the person in each look at a video, for Video Effects' backgrounds (bundled, on-device, nothing sent).
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    implementation("androidx.media3:media3-muxer:1.5.1")   // comes with transformer; VideoJob counts what is written through it
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    // Word Finder: PDF text extraction on-device
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // 26 Dec (formats-100): BZ2 and XZ (Apache-2.0 / public domain); RAR 4 and RAR 5 through libarchive (BSD, Apache-2.0 binding).
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.camera:camera-video:1.4.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
}
