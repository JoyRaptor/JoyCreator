pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
        flatDir {
            dirs("app/libs")
        }
    }
}

rootProject.name = "FadCam"
include(":app")
include(":joybrush-android")
include(":joyassets")   // SHOW-1: install-time Play asset pack with JoyBrush's papers (bundle builds only)
include(":studiokit")   // the Studio's shared UI kit (D.02): colours, colour picker, transform tool
includeBuild("joybrush")   // Joy Brush core (standalone build, substituted as cc.joycreator.joybrush:core)

// Include patched Media3 as composite build for live streaming support
// Clone it once: git clone --depth 1 https://github.com/anonfaded/media3-patched.git /tmp/media3-patched
// Or set your own path in local.properties: media3.patched.path=/your/path
val media3PatchedPath = if (file("local.properties").exists()) {
    val props = java.util.Properties()
    file("local.properties").inputStream().use { props.load(it) }
    props.getProperty("media3.patched.path", "/tmp/media3-patched")
} else {
    "/tmp/media3-patched"
}

if (file(media3PatchedPath).exists()) {
    includeBuild(media3PatchedPath) {
        dependencySubstitution {
            substitute(module("androidx.media3:media3-muxer")).using(project(":lib-muxer"))
            substitute(module("androidx.media3:media3-common")).using(project(":lib-common"))
            substitute(module("androidx.media3:media3-container")).using(project(":lib-container"))
            // Gapless short-speed-clip clock-freeze fix lives in the patched DefaultAudioSink
            // (P1 2026-07-07): the stock artifact would silently drop it.
            substitute(module("androidx.media3:media3-exoplayer")).using(project(":lib-exoplayer"))
            // H.264 Baseline-profile hook lives in the patched DefaultEncoderFactory (2026-07-19):
            // WITHOUT this substitution the Maven transformer ships instead and silently clobbers
            // any requested profile to High (proven by ffprobe on a flag-ON export) — the app-side
            // REQUEST_BASELINE_PROFILE hook only works with the fork's transformer.
            substitute(module("androidx.media3:media3-transformer")).using(project(":lib-transformer"))
            // SHOW-1 (2026-11-14): the fork's transformer and exoplayer bring the fork's own copies of these
            // (unchanged 1.8.0 code), while the app and other Media3 artifacts asked for the Maven ones, so
            // the classes were there twice. The debug build tolerated it; R8 in the release build refuses it.
            substitute(module("androidx.media3:media3-effect")).using(project(":lib-effect"))
            substitute(module("androidx.media3:media3-datasource")).using(project(":lib-datasource"))
            substitute(module("androidx.media3:media3-decoder")).using(project(":lib-decoder"))
            substitute(module("androidx.media3:media3-extractor")).using(project(":lib-extractor"))
            substitute(module("androidx.media3:media3-database")).using(project(":lib-database"))
        }
    }
} else {
    logger.warn("⚠️ Patched Media3 not found at: $media3PatchedPath")
    logger.warn("📥 Clone it with: git clone --depth 1 https://github.com/anonfaded/media3-patched.git $media3PatchedPath")
}
 