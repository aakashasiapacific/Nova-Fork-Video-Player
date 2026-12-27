import com.android.tools.profgen.ArtProfile
import com.android.tools.profgen.ArtProfileSerializer
import com.android.tools.profgen.MetadataVersion

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Test builds (nova-test.yml) say their own number: their workflow counts its runs from 1, and an
// APK only installs over one with the same number or a lower one.
val buildNumber = (System.getenv("NOVA_BUILD_NUMBER") ?: System.getenv("GITHUB_RUN_NUMBER"))?.toIntOrNull() ?: 1
val testRun = System.getenv("NOVA_TEST_RUN")?.toIntOrNull()

// Optional built-in TMDB key: set the TMDB_API_KEY repository secret (CI) or a gradle property.
// With it posters work with no setup; a key pasted in Settings wins over it.
// An unset secret reaches the build as "", so blank values fall through to the property. Only the
// characters of a v3 key (hex) or a v4 token (JWT) are kept, so the Java string literal stays valid.
val tmdbKey: String = (
    System.getenv("TMDB_API_KEY")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("TMDB_API_KEY") as String?)
        ?: ""
    )
    .filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }

// Optional built-in OpenSubtitles.com API key, found the same way: the OPENSUBTITLES_API_KEY
// environment variable (CI secret), else the gradle property. A key pasted in Settings wins over it.
val openSubtitlesKey: String = (
    System.getenv("OPENSUBTITLES_API_KEY")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("OPENSUBTITLES_API_KEY") as String?)
        ?: ""
    )
    .filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }

android {
    namespace = "com.aakash.novafork"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aakash.novafork"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "1.0.$buildNumber" + (testRun?.let { "-test.$it" } ?: "")
        buildConfigField("String", "TMDB_API_KEY", "\"$tmdbKey\"")
        buildConfigField("String", "OPENSUBTITLES_API_KEY", "\"$openSubtitlesKey\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = "novafork"
            keyAlias = "novafork"
            keyPassword = "novafork"
        }
    }

    buildTypes {
        release {
            // R8 (owner: snappier): Compose and the app are optimised; see proguard-rules.pro.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
        // Only for writing the baseline profile (nova-test.yml, "profile"): the release app with its real
        // class and method names, which is what a profile is written in.
        create("named") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            matchingFallbacks += "release"
        }
    }

    // What a start runs (src/main/baselineProfiles/startup-prof.txt) lies together at the front of the
    // app's code, so opening it reads less from storage.
    experimentalProperties["android.experimental.r8.dex-startup-optimization"] = true

    // libVLC ships native code for four ABIs (~45 MB each). One APK per ABI keeps downloads small.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        jniLibs {
            // Compress libVLC's .so files inside the APK: much smaller download for a sideloaded app.
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/INDEX.LIST",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                // Tables of a cipher (Picnic) no network share uses: 1.2 MB.
                "org/bouncycastle/pqc/**",
            )
        }
    }
    testOptions {
        unitTests {
            // Screenshot tests render real layouts and resources with Robolectric.
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "3g"
            }
        }
    }
}

/**
 * Android prepares an app's code (compiles what the profile names) as it installs it only when it is
 * handed the profile with the app, as a store does; an APK opened from a browser or a file manager
 * comes without, and Android then does it days later, when the phone charges unused. Android 15 and
 * later also look inside the APK, at assets/art-profile/baseline.prof, for a profile in the phone's own
 * format. The build makes one for older installers (assets/dexopt); this writes the same profile there.
 */
abstract class InstallProfile : DefaultTask() {
    @get:InputDirectory
    abstract val made: DirectoryProperty

    @get:InputDirectory
    abstract val metadata: DirectoryProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun write() {
        val profile = checkNotNull(ArtProfile(made.file("baseline.prof").get().asFile)) { "No baseline profile was made" }
        val details = checkNotNull(ArtProfile(metadata.file("baseline.profm").get().asFile)) { "The baseline profile has no metadata" }
        val out = assets.file("art-profile/baseline.prof").get().asFile
        out.parentFile.mkdirs()
        out.outputStream().use { profile.addMetadata(details, MetadataVersion.values().last()).save(it, ArtProfileSerializer.V0_1_5_S) }
    }
}

val installProfile = tasks.register<InstallProfile>("installProfile") {
    dependsOn("compileReleaseArtProfile")
    made.set(layout.buildDirectory.dir("intermediates/binary_art_profile/release/compileReleaseArtProfile"))
    metadata.set(layout.buildDirectory.dir("intermediates/binary_art_profile_metadata/release/compileReleaseArtProfile"))
}
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(installProfile, InstallProfile::assets)
    }
}

// Room writes each database version's schema to app/schemas/<database>/<version>.json; commit
// them, migrations are written against them. A plain path (not an @InputDirectory provider) so a
// checkout without the folder still builds: Room creates it.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.13.1")
    // Installs the baseline profile (src/main/baseline-prof.txt) for a faster first launch.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Background library scans on a schedule (Preferences › Sources › Scan schedule).
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Library database
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Network + artwork
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    // Playback engine (3.7.2 is the newest libVLC that does not pull in Kotlin 2.2)
    implementation("org.videolan.android:libvlc-all:3.7.2")

    // SMB browsing (playback itself goes through libVLC's smb2 module)
    implementation("com.hierynomus:smbj:0.13.0")

    // Unit + screenshot tests (CI renders the phone and tablet UI to PNGs for review).
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    testImplementation("io.coil-kt:coil-test:2.7.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
