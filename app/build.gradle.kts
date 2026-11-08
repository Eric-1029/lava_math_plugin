plugins {
    id("com.android.application")
}
android {
    namespace = "com.lavacrafter.math.plugin"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.lavacrafter.math.plugin"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "0.5.0-poc.1"
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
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
    implementation("com.lavacrafter.plugins:math:0.5.0-poc.1")
    implementation("org.matheclipse:matheclipse-core:3.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
}
