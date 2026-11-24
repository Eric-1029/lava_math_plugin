import java.util.Properties

plugins {
    id("com.android.application")
}

// P8: the host's bind permission is signature-level, so a release plugin must carry the host's release
// key. Both apps read the same local files (never committed); without them release builds are unsigned.
val releaseSigningPropertiesFile = File(System.getProperty("user.home"), ".android/release-signing.properties")
val releaseKeystoreFile = File(System.getProperty("user.home"), ".android/my-release-key.jks")
val releaseSigningProperties = Properties()
val hasReleaseSigning = releaseSigningPropertiesFile.exists() && releaseKeystoreFile.exists()
if (hasReleaseSigning) releaseSigningPropertiesFile.inputStream().use { releaseSigningProperties.load(it) }
else println("Release signing files not found. Release builds will be unsigned.")

// P8-2: the build names the exact source it came from (GPL corresponding source), shown on the plugin's screen.
fun gitState(dir: File): String {
    fun git(vararg args: String) = providers.exec { commandLine("git", "-C", dir.path, *args); isIgnoreExitValue = true }
        .standardOutput.asText.map { it.trim() }.getOrElse("")
    val commit = git("rev-parse", "--short=12", "HEAD").ifEmpty { return "unknown" }
    return commit + if (git("status", "--porcelain", "--untracked-files=no").isNotEmpty()) "-dirty" else ""
}
val sourceCommit = gitState(rootDir)
val apiSourceCommit = gitState(rootDir.resolve("../lava_plugin_api"))
android {
    namespace = "com.lavacrafter.math.plugin"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.lavacrafter.math.plugin"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0-alpha.1"
        manifestPlaceholders["hostPackage"] = "com.lavacrafter.notes"
        buildConfigField("String", "HOST_PACKAGE", "\"com.lavacrafter.notes\"")
        buildConfigField("String", "SOURCE_URL", "\"https://github.com/Eric-1029/lava_math_plugin\"")
        buildConfigField("String", "SOURCE_COMMIT", "\"$sourceCommit\"")
        buildConfigField("String", "API_SOURCE_URL", "\"https://github.com/Eric-1029/lava_plugin_api\"")
        buildConfigField("String", "API_SOURCE_COMMIT", "\"$apiSourceCommit\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseSigningProperties.getProperty("storePassword")
                keyAlias = releaseSigningProperties.getProperty("keyAlias")
                keyPassword = releaseSigningProperties.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["hostPackage"] = "com.lavacrafter.notes.debug"
            buildConfigField("String", "HOST_PACKAGE", "\"com.lavacrafter.notes.debug\"")
        }
        create("profile") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".profile"
            signingConfig = signingConfigs.getByName("debug")
            manifestPlaceholders["hostPackage"] = "com.lavacrafter.notes.profile"
            buildConfigField("String", "HOST_PACKAGE", "\"com.lavacrafter.notes.profile\"")
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging.resources {
        merges += setOf("META-INF/LICENSE", "META-INF/LICENSE.txt", "META-INF/NOTICE", "META-INF/NOTICE.txt", "META-INF/services/**")
        pickFirsts += setOf("graphml.xsd", "gexf.xsd", "viz.xsd", "xlink.xsd")
        excludes += setOf("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/OSGI-INF/MANIFEST.MF")
    }
}
dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation("com.lavacrafter.plugins:math:1.0.0-alpha.1")
    implementation("org.matheclipse:matheclipse-core:3.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
}
