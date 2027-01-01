import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
}

// whisper.cpp source location for the native transcription module (see
// app/src/main/cpp/CMakeLists.txt). Mirrors the media3.patched.path convention.
val whisperCppDir: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("whisper.cpp.path") ?: "${rootDir}/../whisper.cpp"
}

android {
    namespace = "com.fadcam"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    val isBundle = gradle.startParameter.taskNames.any { it.lowercase().contains("bundle") }

    // SHOW-1: JoyBrush's papers, grains and watercolour pictures (211 MB) ride in the install-time asset pack
    // :joyassets instead of the base module, which stays under 200 MB (Play itself takes 500, its page on 12-25). Only bundle builds do this; APK builds keep
    // the pictures inside the library jar.
    assetPacks += listOf(":joyassets")

    splits {
        abi {
            // arm64-v8a + armeabi-v7a with a universal APK
            isEnable = !isBundle
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    defaultConfig {
        applicationId = "com.fadcam"
        minSdk = 24
        targetSdk = 36
        versionCode = 38
        versionName = "4.0.0"
        vectorDrawables.useSupportLibrary = true
        // Instrumented tests (app/src/androidTest), run on the cloud emulator by .github/workflows/avatar-emulator.yml
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        // 16 KB native library alignment (Play, targetSdk 35+): our own libraries get the linker flag in
        // src/main/cpp/CMakeLists.txt; vosk 0.3.75 and MediaPipe 0.10.26.1 ship aligned libraries. Done:
        // libtask_vision_jni.so is gone: Smart Detection uses MediaPipe's ObjectDetector, see tasks/audits/launch_checks_20261113.md
        // Generate full native debug symbols so they can be uploaded to Play Console
        ndk {
            debugSymbolLevel = "FULL"
            // whisper.cpp native build: arm64-v8a only for now (the sideload
            // target). armeabi-v7a can be re-added once arm64 is validated.
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += "-DWHISPER_DIR=${whisperCppDir.replace('\\', '/')}"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        // The Play upload key (SHOW-1). It lives OUTSIDE the repository (D:/JoyCreator-keys/) and its passwords
        // come from environment variables or the git-ignored local.properties, never from a tracked file.
        // How to set it up and back it up: tasks/launch/PLAY_UPLOAD_KEY.md
        create("release") {
            val props = Properties()
            rootProject.file("local.properties").takeIf { it.exists() }?.inputStream().use { stream ->
                stream?.let { props.load(it) }
            }
            fun secret(name: String): String =
                providers.environmentVariable("JOY_$name").orNull ?: props.getProperty(name, "")
            val keystoreFile = secret("KEYSTORE_FILE")
            // Only set storeFile if keystore file path is provided and exists
            if (keystoreFile.isNotEmpty() && file(keystoreFile).exists()) {
                storeFile = file(keystoreFile)
                storePassword = secret("KEYSTORE_PASSWORD")
                keyAlias = secret("KEY_ALIAS")
                keyPassword = secret("KEY_PASSWORD")
            }
        }
    }
    
    // Helper: check if release signing config is valid
    val releaseSigningConfigValid = signingConfigs.getByName("release").storeFile != null

    buildTypes {
        debug {
            applicationIdSuffix = ".beta"
            isDebuggable = true
            versionNameSuffix = "-beta10" // Increment the beta version suffix for each release. Use `beta1` for the first beta release, then `beta2`, etc.
            resValue("string", "app_name", "Joy Creator Beta")
        }
        
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isDebuggable = false
            // Signed only where the upload key is (this PC). Elsewhere (the GitHub cloud build) the release comes
            // out unsigned and is signed afterwards on the PC; an empty signing config made the bundle task crash.
            signingConfig = if (releaseSigningConfigValid) signingConfigs.getByName("release") else null
        }
        
    }

    flavorDimensions += "pro"

    productFlavors {
        // The side-loaded build: everything, under the old app ID.
        create("default") {
            dimension = "pro"
            buildConfigField("boolean", "PLAY_BUILD", "false")
        }
        // The Google Play build (SHOW-1): src/play/AndroidManifest.xml removes the disguise icons, the
        // accessibility screenshot service, all-files access and the privacy black screen; BuildConfig.PLAY_BUILD
        // hides their settings rows. Its app ID is the one property in gradle.properties.
        create("play") {
            dimension = "pro"
            applicationId = providers.gradleProperty("joycreator.playApplicationId").get()
            buildConfigField("boolean", "PLAY_BUILD", "true")
            // SH2-d: the Play app starts its own numbering at 1.0.0; the side-loaded build keeps FadCam's 4.x.
            // versionCode 100 sits above every test install of this app ID so far (38) and can only go up.
            versionName = "1.0.0"
            versionCode = 100
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    sourceSets {
        getByName("main") {
            java.srcDir("libs/AppLockLibrary/src/main/java")
            res.srcDir("libs/AppLockLibrary/src/main/res")
        }
        // NOTE: Removed setSrcDirs(emptyList()) to enable test source detection
        // getByName("test").java.setSrcDirs(emptyList<String>())
        // getByName("androidTest").java.setSrcDirs(emptyList<String>())
        
    }

    packaging {
        jniLibs {
            excludes += listOf("**/x86/**", "**/x86_64/**", "**/mips/**", "**/mips64/**")
            // OpenCV and ffmpeg-kit both bundle libc++_shared.so. Keep one copy.
            pickFirsts += listOf("**/libc++_shared.so")
            // Enable 16KB page size alignment for Android 15 compatibility
            useLegacyPackaging = false
        }
        resources {
            excludes += listOf(
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/DEPENDENCIES",
                "META-INF/*.kotlin_module",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "**/*.kotlin_metadata",
                "**/*.kotlin_builtins",
                "**/*.proto",
                "assets/PSDs/**"  // Exclude PSD source files from release APK
            )
            // SHOW-1: bundle builds take JoyBrush's pictures from the :joyassets pack, not the base module.
            if (isBundle) excludes += "joybrush/assets/**"
        }
    }

    androidResources {
        noCompress.add("xml")
        additionalParameters.add("--no-version-vectors")
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        disable += "MissingTranslation"
    }
}

// Joy Portal: the room's page is portal/ui itself, copied into the APK's assets at build time (never a second copy
// in git). ui/art is untracked and may be missing: the copy then just has no art.
val portalUiAssets = layout.buildDirectory.dir("generated/portalAssets")
val copyPortalUi = tasks.register<Sync>("copyPortalUi") {
    from(rootProject.file("portal/ui"))
    from(rootProject.file("portal/windows/ui")) { include("explorer.js", "explorer.css") }
    into(portalUiAssets.map { it.dir("portalui") })
}
android.sourceSets.getByName("main").assets.srcDir(portalUiAssets.get().asFile)
tasks.named("preBuild") { dependsOn(copyPortalUi) }

// Joy Portal: the engine (portal/crates/android, Rust) as libjoyportal.so. Built by cargo on GitHub's runners (CI),
// and on a PC only when asked (-Pjoyportal.native=true: it takes minutes and gigabytes). Without the library the app
// builds and runs the same, and the Portal room says its engine is missing.
val portalNative = System.getenv("CI") == "true" || providers.gradleProperty("joyportal.native").orNull == "true"
val portalCargo: String? = run {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val name = if (windows) "cargo.exe" else "cargo"
    (System.getenv("PATH").orEmpty().split(File.pathSeparator) + "${System.getProperty("user.home")}/.cargo/bin")
        .map { File(it, name) }.firstOrNull { it.isFile }?.absolutePath
}
if (portalNative && portalCargo != null && rootProject.file("portal/crates/android").isDirectory) {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val host = when {
        windows -> "windows-x86_64"
        System.getProperty("os.name").startsWith("Mac") -> "darwin-x86_64"
        else -> "linux-x86_64"
    }
    val tools = android.ndkDirectory.resolve("toolchains/llvm/prebuilt/$host/bin").absolutePath
    val target = "aarch64-linux-android"
    val cargoOut = System.getenv("CARGO_TARGET_DIR") ?: rootProject.file("portal/target/android").absolutePath
    val libs = layout.buildDirectory.dir("generated/portalJniLibs")
    val addTarget = tasks.register<Exec>("portalRustTarget") {
        // Already there on a PC that builds Portal; a fresh runner fetches it.
        commandLine(File(portalCargo).resolveSibling(if (windows) "rustup.exe" else "rustup").absolutePath,
            "target", "add", target)
    }
    val compile = tasks.register<Exec>("portalRustLibrary") {
        dependsOn(addTarget)
        workingDir = rootProject.file("portal")
        commandLine(portalCargo, "build", "--release", "-p", "joyportal-android", "--target", target)
        val clang = "$tools/${target}24-clang" + if (windows) ".cmd" else ""
        environment("CARGO_TARGET_DIR", cargoOut)
        environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", clang)
        environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
        environment("CC_aarch64_linux_android", clang)
        environment("AR_aarch64_linux_android", "$tools/llvm-ar" + if (windows) ".exe" else "")
    }
    val pack = tasks.register<Sync>("portalRustPack") {
        dependsOn(compile)
        from("$cargoOut/$target/release/libjoyportal.so")
        into(libs.map { it.dir("arm64-v8a") })
    }
    android.sourceSets.getByName("main").jniLibs.srcDir(libs.get().asFile)
    // Only packaging needs it, so compile checks and tests do not pay for it.
    tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
        .configureEach { dependsOn(pack) }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation(libs.activity)
    implementation(libs.appcompat)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.core)
    implementation(libs.camerax.extensions)
    implementation(libs.camerax.view)
    implementation(libs.zxing.android.embedded)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.video)
    implementation(libs.constraintlayout)
    implementation(libs.gridlayout)
    implementation(libs.core.ktx)
    // Media3 ExoPlayer for playback (replacing deprecated exoplayer2)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)
    // Media3 Transformer + Effect for Faditor Mini video editing
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    // AndroidX Media for MediaStyle notifications
    implementation(libs.media)
    implementation(libs.glide)
    implementation(libs.gson)
    implementation(libs.material)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)
    implementation(libs.okhttp)
    // TensorFlow Lite and its Task Vision library were removed 2026-11-13: Smart Detection now runs through
    // MediaPipe's ObjectDetector (below), because libtask_vision_jni.so is not 16 KB aligned.
    implementation(libs.opencv.android)
    implementation(libs.swiperefreshlayout)
    implementation(libs.viewpager2)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.core.splashscreen)
    implementation(libs.documentfile)
    implementation(libs.localbroadcastmanager)
    implementation(libs.room.runtime)

    // JB-0.05: the Joy Brush screen (JoyBrushActivity) and its pen input.
    implementation(project(":joybrush-android"))
    implementation(project(":studiokit"))
    
    // Media3 for fragmented MP4 muxing (patched for live streaming via composite build)
    implementation(libs.media3.muxer)
    implementation(libs.media3.common)
    implementation(libs.media3.container)
    
    // NanoHTTPD for HTTP streaming server
    implementation(libs.nanohttpd.core)
    
    // MP4Parser for reliable MP4 box structure parsing
    implementation("com.googlecode.mp4parser:isoparser:1.1.22")

    // Vosk offline speech recognition (word-level timestamps) for transcript
    // editing + on-screen captions. Model is downloaded on first use, not bundled.
    implementation("com.alphacephei:vosk-android:0.3.75")

    // MediaPipe Tasks Vision — FaceLandmarker for the Avatar Studio face tracker
    // (PLAN_AVATAR_STUDIO A2 / Fable-day spec D4). USER-GATED dep; the face
    // model ships as assets/mediapipe/face_landmarker.task. Drives the same
    // TrackingFrame contract the synthetic source proved on device.
    implementation("com.google.mediapipe:tasks-vision:0.10.26.1")

    // VOX-1: ONNX Runtime runs DeepFilterNet3 (assets/deepfilternet3/, MIT) for "Remove background
    // noise". 1.32.0 ships 16 KB-aligned arm64 libraries. The harness test (run-deepfilternet.sh)
    // uses the desktop jar of the same version.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    annotationProcessor(libs.compiler)
    annotationProcessor(libs.room.compiler)

    implementation(mapOf("name" to "ffmpeg-kit-full-6.0-2.LTS", "ext" to "aar"))
    implementation(libs.smart.exception.java)
    implementation(fileTree(mapOf("dir" to "libs/aar", "include" to listOf("*.aar"))))

    // Unit Testing Dependencies (Local JVM tests - fast, no device needed)
    testImplementation(libs.junit)
    testImplementation("org.mockito:mockito-core:5.2.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.1.0")
    testImplementation("org.json:json:20240303")
    
    // Android Instrumented Testing (runs on device/emulator)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
