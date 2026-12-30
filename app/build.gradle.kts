import javax.inject.Inject
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The signing key stays on the maintainer's machine. keystore.properties and
// every keystore file are ignored by git. CI writes the file from repository
// secrets: the upload key for the Play bundle, the release key for the GitHub
// release. Without the file, release builds come out unsigned. Pass
// -PdebugSignRelease to sign them with the debug key instead, so they install
// for testing (CI does this for its emulator measurements).
val uploadKey = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { file ->
    Properties().apply { file.inputStream().use { load(it) } }
}
val debugSignRelease = providers.gradleProperty("debugSignRelease").isPresent

android {
    namespace = "io.github.abooodbah.leanslides"
    compileSdk = 36
    // r28 links native code for 16 KB pages by default, which Google Play
    // requires for apps that target Android 15 or later.
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "io.github.abooodbah.leanslides"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Phones (arm64-v8a, armeabi-v7a) and the x86_64 emulator CI uses.
        // Google Play gives each phone only its own ABI from the bundle.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // The desktop core, built with the NDK: app/src/main/cpp/CMakeLists.txt.
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }


    signingConfigs {
        if (uploadKey != null) {
            create("upload") {
                storeFile = rootProject.file(uploadKey.getProperty("storeFile"))
                storePassword = uploadKey.getProperty("storePassword")
                keyAlias = uploadKey.getProperty("keyAlias")
                keyPassword = uploadKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug").takeIf { debugSignRelease }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        htmlReport = true
        xmlReport = false
    }

    // The dependency list that AGP encrypts for Google Play is kept out of
    // the APK and kept in the Play bundle.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    // The Language choice can show Chinese, Japanese or Russian on a phone set to
    // another language. From a bundle, Google Play installs only the phone's
    // own languages, so the strings stay in the base APK.
    bundle {
        language {
            enableSplit = false
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = false
    }

    // Only kotlin-reflect reads the compiler's metadata, and the app does not
    // use it.
    packaging {
        resources {
            excludes += listOf("kotlin/**", "kotlin-tooling-metadata.json", "META-INF/*.kotlin_module")
        }
    }
}

// The instrumented tests read every committed test file and its golden
// answer from the test APK's assets: fixtures/<path> (without the generator
// scripts) and golden/<path>.txt.
abstract class TestAssets : DefaultTask() {
    @get:InputDirectory abstract val fixtures: DirectoryProperty
    @get:InputDirectory abstract val golden: DirectoryProperty
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            from(fixtures) {
                exclude("**/*.py")
                into("fixtures")
            }
            from(golden) { into("golden") }
            into(output)
        }
    }
}

val testAssets = tasks.register<TestAssets>("testAssets") {
    fixtures.set(rootProject.layout.projectDirectory.dir("fixtures"))
    golden.set(rootProject.layout.projectDirectory.dir("golden"))
}

androidComponents {
    onVariants { variant ->
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(testAssets, TestAssets::output)
    }
}

// The JVM tests read files Gradle does not track as their inputs: the source
// manifest and every text file in the repository. Without this, a changed
// manifest leaves the test task "up to date" and an old pass is reported.
tasks.withType<Test>().configureEach {
    outputs.upToDateWhen { false }
    outputs.cacheIf { false }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // org.json is part of Android, but only as stubs in JVM tests.
    testImplementation("org.json:json:20240303")

    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
