// SHOW-1: the Play Asset Delivery pack that carries JoyBrush's papers, grains and watercolour pictures.
//
// Why: the base stays under 200 MB (Google Play took no more then; its page says 500 MB on 12-25), and those
// pictures were 211 MB of a 294 MB bundle. An
// install-time pack arrives with the app (the person sees one install, nothing extra to tap) and is not counted
// in the base. The app reads the files through AssetManager at the same relative path the jar uses
// (joybrush/assets/...), see joybrush-android JoyBrushAssets and androidkit PackagedAssets.
//
// The files themselves stay where they are (joybrush/assets). Before the pack is assembled this module copies them
// into src/main/assets (git-ignored), so there is one source of truth and no second copy in the repository.
// Only bundle builds use the pack; APK builds (debug, side-loaded, smoke) keep the pictures inside the library jar.
plugins {
    alias(libs.plugins.androidAssetPack)
}

assetPack {
    packName.set("joyassets")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}

val syncJoyAssets = tasks.register<Sync>("syncJoyAssets") {
    from(rootProject.file("joybrush/assets")) {
        include("grain/**", "paper/**", "watercolour/**")
    }
    into(layout.projectDirectory.dir("src/main/assets/joybrush/assets"))
}

// Anything that gathers or packages this pack's assets waits for the copy.
tasks.configureEach {
    if (name != "syncJoyAssets" && (name.contains("ssets") || name.contains("Pack") || name.contains("bundle"))) {
        dependsOn(syncJoyAssets)
    }
}
