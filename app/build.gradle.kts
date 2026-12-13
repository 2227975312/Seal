@file:Suppress("UnstableApiUsage")

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.room)
    alias(libs.plugins.ktfmt.gradle)
}

val keystorePropertiesFile: File = rootProject.file("keystore.properties")

val baseVersionName = currentVersion.name
val currentVersionCode = currentVersion.code.toInt()

android {
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    if (keystorePropertiesFile.exists()) {
        val keystoreProperties = Properties().apply {
            keystorePropertiesFile.inputStream().use { load(it) }
        }
        signingConfigs {
            create("localSigning") {
                keyAlias = keystoreProperties["keyAlias"].toString()
                keyPassword = keystoreProperties["keyPassword"].toString()
                storeFile = file(keystoreProperties["storeFile"]!!)
                storePassword = keystoreProperties["storePassword"].toString()
            }
        }
    }

    buildFeatures { resValues = true }

    defaultConfig {
        applicationId = "com.junkfood.seal"
        minSdk = 37
        targetSdk = 37
        versionCode = currentVersionCode

        versionName = baseVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    room { schemaDirectory("$projectDir/schemas") }
    ksp { arg("room.incremental", "true") }

    buildTypes {
        release {
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("localSigning")
            }
        }
        debug {
            ndk { abiFilters += setOf("arm64-v8a", "x86_64") }
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("localSigning")
            }
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Seal Debug")
        }
    }

    lint { disable.addAll(listOf("MissingTranslation", "ExtraTranslation", "MissingQuantity")) }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        jniLibs.useLegacyPackaging = true
        // These contain compressed toolchains, not ELF binaries.
        jniLibs.keepDebugSymbols += "**/*.zip.so"
    }
    androidResources { generateLocaleConfig = true }

    namespace = "com.junkfood.seal"
}

ktfmt { kotlinLangStyle() }

// FFmpeg 0.18.1 embeds five 4 KiB WebP libraries inside libffmpeg.zip.so.
// Remove this workaround once upstream issue 365 is fixed for both ABIs.
val ffmpegInput = configurations.create("ffmpegInput") {
    isCanBeConsumed = false
    isTransitive = false
}
val prepareFfmpeg = tasks.register<Exec>("prepareFfmpeg") {
    val tools = rootProject.layout.projectDirectory.dir("tools")
    val ndk = androidComponents.sdkComponents.sdkDirectory.get().dir("ndk/28.2.13676358")
    val work = layout.buildDirectory.dir("webp").get()
    val output = layout.buildDirectory.file("patched/ffmpeg.aar").get()
    val original = ffmpegInput.incoming.files
    inputs.files(original, tools.file("ffmpeg_16k.py"), tools.file("check_apk.py"))
    inputs.file(ndk.file("source.properties"))
    outputs.file(output)
    localState.register(work)
    val python = if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
    doFirst {
        commandLine(python, "-B", tools.file("ffmpeg_16k.py"), ndk, work, original.singleFile, output)
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("kotlin.RequiresOptIn") }
}

dependencies {
    implementation(project(":color"))

    implementation(libs.bundles.core)
    implementation(libs.androidx.documentfile)

    implementation(libs.androidx.lifecycle.runtimeCompose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.androidxCompose)
    implementation(libs.bundles.accompanist)

    implementation(libs.coil.kt.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)

    implementation(libs.bundles.youtubedlAndroid)
    ffmpegInput(libs.youtubedl.android.ffmpeg)
    implementation(files(prepareFfmpeg))

    implementation(libs.mmkv)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.espresso.core)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
