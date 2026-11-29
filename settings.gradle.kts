pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases") { name = "NeoForged" }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    // Keep in sync with moddev in gradle/libs.versions.toml.
    id("net.neoforged.moddev.repositories") version "2.0.147"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        // Jade (M3 task 11), published on Modrinth's maven; limited to its group.
        exclusiveContent {
            forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
            filter { includeGroup("maven.modrinth") }
        }
        // FTB Teams (optional team compat in Lib, compileOnly); limited to FTB's group.
        exclusiveContent {
            forRepository { maven("https://maven.ftb.dev/releases") { name = "FTB" } }
            filter { includeGroup("dev.ftb.mods") }
        }
    }
}

rootProject.name = "maxtech"

include(":lib:common", ":lib:neoforge")
include(":storage:common", ":storage:neoforge")
include(":farms:common", ":farms:neoforge")
