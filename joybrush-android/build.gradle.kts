// joybrush-android: the app-facing Joy Brush module (JB-0.05).
//
// One Activity, hosting cc.joycreator.joybrush.androidkit.JbCanvasView. The engine is NOT copied
// into the app: the root settings.gradle.kts adds includeBuild("joybrush"), and that composite
// build substitutes the two coordinates below with joybrush/core and joybrush/androidkit.

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.net.URLClassLoader
import java.util.TreeSet
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinAndroid)
}

android {
    namespace = "cc.joycreator.joybrush.android"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Spec form was android { kotlinOptions { jvmTarget = "17" } }; kotlinOptions is deprecated in
// AGP 8 / KGP 2.2 in favour of the extension-level compilerOptions block.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    // core is listed alongside androidkit on purpose: androidkit hides core behind
    // `implementation`, but JbCanvasView.Brush exposes core types (TipShape, Accumulate) and the
    // Eraser control calls Brush.copy(...), which needs those types on the compile classpath.
    implementation("cc.joycreator.joybrush:core")
    implementation("cc.joycreator.joybrush:androidkit")
    implementation(libs.core.ktx)
    implementation(project(":studiokit"))   // D.02: the Studio's colour picker and transform tool, shared not copied
}

// ── The Android system files Robolectric runs the tests on ──
// Robolectric fetches them by itself in the middle of the tests, with no second try: one "429 Too Many Requests" from Maven
// Central failed eight test classes (12-25). So Gradle fetches them first, with its own retries, its cache, and
// tools/cloud/gradlew-retry.sh around it, and puts them where Robolectric looks before it asks the internet:
// ~/.m2/repository. One that is there already is not fetched. Which file belongs to which Android is asked of the
// Robolectric the tests use, so a new Robolectric needs no change here. If that ever cannot be read, or a test asks for
// an Android not found below, Robolectric fetches it as before.

/** The Android versions the tests name (`@Config(sdk = [28])`), and the one a test gets that names none. */
fun androidsInTests(): Set<Int> {
    val named = Regex("""\bsdk\s*=\s*\[([\d,\s]+)]""")
    val found = TreeSet<Int>()
    fileTree("src/test") { include("**/*.kt", "**/*.java") }.forEach { f ->
        named.findAll(f.readText()).forEach { m -> m.groupValues[1].split(',').mapNotNullTo(found) { it.trim().toIntOrNull() } }
    }
    android.defaultConfig.minSdk?.let(found::add)
    return found
}

/** What Robolectric itself would ask Maven for, "group:name:version", for each of [levels]. */
fun robolectricAndroids(levels: Set<Int>): List<String> {
    val jars = configurations["debugUnitTestRuntimeClasspath"].incoming.artifactView {
        isLenient = true
        componentFilter { it is org.gradle.api.artifacts.component.ModuleComponentIdentifier }
        attributes { attribute(Attribute.of("artifactType", String::class.java), "jar") }
    }.files
    return URLClassLoader(jars.map { it.toURI().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader()).use { loader ->
        val asks = loader.loadClass("org.robolectric.internal.dependency.DependencyResolver")
        val asked = ArrayList<String>()
        val listener = Proxy.newProxyInstance(loader, arrayOf(asks)) { _, _, args ->
            val jar = args[0]
            fun part(name: String) = jar.javaClass.getMethod(name).invoke(jar) as String
            asked += "${part("getGroupId")}:${part("getArtifactId")}:${part("getVersion")}"
            throw IllegalStateException("only asking")
        }
        val provider = loader.loadClass("org.robolectric.plugins.DefaultSdkProvider").getConstructor(asks).newInstance(listener)
        val sdk = loader.loadClass("org.robolectric.pluginapi.Sdk")
        for (one in provider.javaClass.getMethod("getSdks").invoke(provider) as Collection<*>) {
            if (sdk.getMethod("getApiLevel").invoke(one) as Int !in levels) continue
            try { sdk.getMethod("getJarPath").invoke(one) } catch (_: InvocationTargetException) {}
        }
        asked
    }
}

val localMaven = File(System.getProperty("user.home"), ".m2/repository")
/** The files that are not on this machine yet. Each by itself: together Gradle takes them for versions of one library and keeps the newest. */
val androidJars = provider {
    val wanted = try { robolectricAndroids(androidsInTests()) } catch (e: Exception) {
        logger.warn("Robolectric could not be asked for its Android files, so it fetches them during the tests: $e")
        emptyList()
    }
    wanted.filter {
        val (group, name, version) = it.split(':')
        !localMaven.resolve("${group.replace('.', '/')}/$name/$version/$name-$version.jar").isFile
    }.map { configurations.detachedConfiguration(dependencies.create(it)).apply { isTransitive = false } }
}

abstract class PutAndroidJars : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val jars: ConfigurableFileCollection
    @get:Internal abstract val repository: DirectoryProperty

    @TaskAction fun put() {
        for (jar in jars) {
            val name = "android-all-instrumented"
            val version = jar.name.removePrefix("$name-").removeSuffix(".jar")
            val to = repository.get().asFile.resolve("org/robolectric/$name/$version/${jar.name}")
            if (to.isFile) continue
            to.parentFile.mkdirs()
            val part = File.createTempFile("part", ".jar", to.parentFile)   // whole or not there: two builds may do this at once
            jar.copyTo(part, overwrite = true)
            if (!part.renameTo(to)) part.delete()
            logger.lifecycle("Robolectric's Android $version is in place")
        }
    }
}

val putAndroidJars = tasks.register<PutAndroidJars>("robolectricAndroidJars") {
    jars.from(androidJars)
    repository.set(localMaven)
}
tasks.withType<Test>().configureEach { dependsOn(putAndroidJars) }
