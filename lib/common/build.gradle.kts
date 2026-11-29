plugins {
    id("maxtech.common")
}

// NeoForge 26.1.2's transfer api, vendored for 1.21.1 under lib.shim.transfer (NOTICE-transfer.md), as its own jar
// under LGPL-2.1-only, nested in Lib's jar (lib/neoforge's jarJar) and kept out of Lib's classes. bridge/legacy is
// Lib's own code and stays in Lib's jar. A game library, not a mod: FML loads it in the game layer with Lib, so its
// classes and Lib's see each other both ways; no package may be in both jars (checkTransferJar in lib/neoforge).
val transferRoot = "dev/silencebound/maxtech/lib/shim/transfer/"
val transferVersion = providers.gradleProperty("lib_version").get()
val transferJar = tasks.register<Jar>("transferJar") {
    archiveBaseName = "maxtech_lib-transfer"
    archiveVersion = transferVersion
    from(sourceSets["api"].output) {
        include("$transferRoot**")
        exclude("${transferRoot}bridge/legacy/**")
    }
    includeEmptyDirs = false
    from(files("NOTICE-transfer.md", "LICENSE-transfer.txt")) { into("META-INF") }
    manifest {
        attributes(
            "FMLModType" to "GAMELIBRARY",
            "Automatic-Module-Name" to "dev.silencebound.maxtech.lib.transfer",
            "Implementation-Title" to "MaxTech Lib vendored NeoForge transfer api",
            "Implementation-Version" to transferVersion,
        )
    }
}

configurations.consumable("transferElements") {
    outgoing.artifact(transferJar)
    outgoing.capability("dev.silencebound.maxtech.lib:maxtech_lib-transfer:$transferVersion")
}

// The api jar and the sources jars hold the vendored transfer api's classes or sources too (lib.shim.transfer is in the
// api source set, which addons compile against), so they carry its LGPL-2.1 text and notice next to Lib's own licence
// texts.
for (name in listOf("apiJar", "apiSourcesJar", "sourcesJar", "jar")) {
    tasks.named<Jar>(name) {
        from(files("NOTICE-transfer.md", "LICENSE-transfer.txt")) { into("META-INF") }
        from(rootProject.files("LICENSE", "COPYING", "COPYING.LESSER")) { into("META-INF") }
    }
}
