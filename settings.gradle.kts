pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "lava_math_plugin"
include(":app")
includeBuild("../lava_plugin_api")
