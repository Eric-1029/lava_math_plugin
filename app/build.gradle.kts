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
        versionName = "0.1.0-poc.1"
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("com.lavacrafter.plugins:api:0.1.0-poc.1")
    implementation("net.objecthunter:exp4j:0.4.8")
}
