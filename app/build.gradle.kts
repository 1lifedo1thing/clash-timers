import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Release signing is optional and stays OUTSIDE the project (never commit it). Put storeFile,
 * storePassword, keyAlias and keyPassword in ~/.android-signing/clashtimers/keystore.properties,
 * or pass another file with -PclashtimersSigning=<path to keystore.properties>.
 * Without one, assembleRelease builds an unsigned APK. See "Building from source" in the README.
 */
val signingPropsFile: File = (findProperty("clashtimersSigning") as String?)?.let(::File)
    ?: File(System.getProperty("user.home"), ".android-signing/clashtimers/keystore.properties")
val signingProps: Properties? = signingPropsFile.takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use(::load) }
}

/**
 * Development API key (1.2): `COC_API_KEY` in local.properties (never committed), or the environment.
 * Only debug builds get it (as BuildConfig.DEV_COC_API_KEY); release builds use the key saved in the app.
 */
val devCocApiKey: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(props::load)
    (props.getProperty("COC_API_KEY") ?: System.getenv("COC_API_KEY") ?: "").trim()
}
fun javaString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.kuswa.clashtimer"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.kuswa.clashtimer"
        minSdk = 26
        targetSdk = 37
        // Bump both for every release; a lower versionCode can't install over a higher one.
        versionCode = 5
        versionName = "1.2.0"
        // Shown in crash reports (crash/CrashReporter.kt). R8 is off in every build (see release below).
        manifestPlaceholders["r8"] = "off"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingProps != null) {
            create("release") {
                storeFile = File(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEV_COC_API_KEY", javaString(devCocApiKey))
        }
        release {
            buildConfigField("String", "DEV_COC_API_KEY", "\"\"")
            // Without keystore.properties Gradle builds app-release-unsigned.apk, which phones refuse to install.
            signingConfig = signingConfigs.findByName("release")
            // R8 is OFF on purpose: 1.0.1's R8 build crashed at start-up on Android 10
            // with IllegalAccessError (a merged Kotlin class could no longer reach a package-private
            // one). The app goes to many different phones, so no code shrinking or renaming.
            // Resource shrinking needs R8 code shrinking, so it is off too.
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // Robolectric screenshot tests (part 6) inflate the real layouts, drawables and font.
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
/**
 * `./gradlew archiveRelease` = assembleRelease, then copies app-release.apk to ClashTimers-<version>.apk
 * in the project root. R8 is off, so there is no mapping file: crash reports are readable as-is.
 */
abstract class ArchiveReleaseTask : DefaultTask() {
    @get:InputFile abstract val apk: RegularFileProperty
    @get:OutputFile abstract val apkOut: RegularFileProperty

    @TaskAction
    fun archive() {
        apk.get().asFile.copyTo(apkOut.get().asFile, overwrite = true)
        logger.lifecycle("APK -> ${apkOut.get().asFile}")
    }
}

val releaseVersion = android.defaultConfig.versionName!!
tasks.register<ArchiveReleaseTask>("archiveRelease") {
    dependsOn("assembleRelease")
    apk.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    apkOut.set(rootProject.layout.projectDirectory.file("ClashTimers-$releaseVersion.apk"))
}

// Unit tests run on JDK 21: Robolectric 4.14 (the newest that loads its native graphics from a
// user folder with a space in it) can't instrument JDK 25 class files. Gradle downloads JDK 21 once.
tasks.withType<Test>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    // Screenshot tests (part 6) write their images here; -Precord=true re-records the goldens.
    systemProperty("screenshots.dir", rootProject.file("app/src/test/screenshots").absolutePath)
    systemProperty("screenshots.record", (findProperty("record") as String?) ?: "false")
}
