pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "AzObfuscator"

include("archive")
include("analysis")
include("mapping")
include("protection")
include("verification")
include("core")
include("app")
include("test-fixtures:simple-plugin")
include("test-fixtures:reflection-plugin")
