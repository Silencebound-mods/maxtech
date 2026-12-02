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
        // JEI and Ars Nouveau, limited to their groups so nothing else resolves from here (JEI's runtime jar depends on
        // mezz_config).
        exclusiveContent {
            forRepository { maven("https://maven.blamejared.com") { name = "BlameJared" } }
            filter {
                includeGroup("mezz.jei")
                includeGroup("net.mezzdev.config")
                includeGroup("com.hollingsworth.ars_nouveau")
            }
        }
        // Roughly Enough Items and Cloth Config, from shedaniel's maven; Architectury from its own.
        exclusiveContent {
            forRepository { maven("https://maven.shedaniel.me") { name = "Shedaniel" } }
            filter {
                includeGroup("me.shedaniel")
                includeGroup("me.shedaniel.cloth")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.architectury.dev") { name = "Architectury" } }
            filter { includeGroup("dev.architectury") }
        }
        // Jade (M3 task 11), published on Modrinth's maven; limited to its group.
        exclusiveContent {
            forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
            filter { includeGroup("maven.modrinth") }
        }
        // CC: Tweaked (optional peripheral compat in Storage, compileOnly); limited to its group.
        exclusiveContent {
            forRepository { maven("https://maven.squiddev.cc") { name = "SquidDev" } }
            filter { includeGroup("cc.tweaked") }
        }
        // CurseForge files through CurseMaven (Building Gadgets 2 and Thaumaturge, published on CurseForge only); limited to its group.
        exclusiveContent {
            forRepository { maven("https://www.cursemaven.com") { name = "CurseMaven" } }
            filter { includeGroup("curse.maven") }
        }
        // FTB Teams (optional team compat in Lib, compileOnly); limited to FTB's group.
        exclusiveContent {
            forRepository { maven("https://maven.ftb.dev/releases") { name = "FTB" } }
            filter { includeGroup("dev.ftb.mods") }
        }
        // Mekanism (optional chemical compat in Lib and Storage); limited to its group.
        exclusiveContent {
            forRepository { maven("https://modmaven.dev/") { name = "ModMaven" } }
            filter { includeGroup("mekanism") }
        }
    }
}

rootProject.name = "maxtech"

include(":lib:common", ":lib:neoforge")
include(":storage:common", ":storage:neoforge")
include(":farms:common", ":farms:neoforge")
