import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    id("maxtech.neoforge")
}

val common = project(":lib:common")

dependencies {
    // GuideME draws every MaxTech mod's guide (lib.neoforge.api.guide.Guides) and is required. It is bundled in Lib's
    // jar (NeoForge jar-in-jar), so players install nothing extra; when another mod (AE2) brings a newer GuideME, FML
    // loads only the newest one. The range is GuideME's 1.21.1 line. Mods above Lib get it on their dev runtime
    // classpath from maxtech.neoforge.
    implementation(libs.guideme)
    jarJar(libs.guideme) {
        version {
            strictly("[21.1,21.2)")
            prefer(libs.versions.guideme.get())
        }
    }
    // The vendored transfer api's own LGPL-2.1 jar (lib/common's transferJar, lib/common/NOTICE-transfer.md).
    jarJar(project(common.path, "transferElements"))
    // JEI is optional (compat.jei, the categories of machine recipe types); only its API is compiled against.
    compileOnly(libs.jei.common.api)
    // REI is optional too (compat.rei, overlay exclusion zones); only its API is compiled against, never bundled.
    compileOnly(libs.rei.neoforge)
    // EMI (MIT) is optional too (compat.emi, the same categories); compiled against only, never bundled. Same Modrinth
    // version as Storage's (5sIPA1To = emi 1.1.24+1.21.1+neoforge). Unit tests load it as plain classes.
    val emi = "maven.modrinth:emi:5sIPA1To"
    compileOnly(emi)
    testImplementation(emi)
    // KubeJS is optional (compat.kubejs, shared schema helpers); compile against it only, never bundled.
    compileOnly(libs.kubejs)
    compileOnly(libs.rhino)
    // Jade is optional too (compat.jade) and has no separate API artifact, so the mod jar is compiled against and joins
    // the dev runs the same way.
    compileOnly(libs.jade.neoforge)
    runtimeOnly(libs.jade.neoforge)
    // FTB Teams is optional (compat.ftbteams) and All Rights Reserved: compiled against only, never bundled. Not
    // transitive, since only its API classes are used; it stays out of dev runs because it needs FTB Library.
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    // FTB's team events are Architectury events (FTB Teams requires Architectury, so it is there whenever FTB is).
    compileOnly(libs.architectury.neoforge) { isTransitive = false }
    // Mekanism (MIT) is optional (compat.mekanism, the chemical resource type); compiled against its api jar only, never
    // bundled. Storage's dev runs load the whole mod with -PwithMekanism=true, and so do Lib's (the chemical kind's
    // bridge conformance GameTest); never datagen or the jar.
    compileOnly(variantOf(libs.mekanism) { classifier("api") })
    // The side configuration (MekanismSides) is not in the api jar: compile against the main jar too, never at runtime.
    compileOnly(libs.mekanism) { isTransitive = false }
    val withMekanism = providers.gradleProperty("withMekanism").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withMekanism) {
        runtimeOnly(libs.mekanism)
    }
    // Ars Nouveau (GPL) is optional (compat.arsnouveau, the Source resource type); compiled against only, never bundled.
    // With withArs=true it joins the dev runs with GeckoLib and Curios, which it requires (the Source bridge's
    // conformance GameTest); never datagen or the jar.
    compileOnly(libs.ars.nouveau) { isTransitive = false }
    val withArs = providers.gradleProperty("withArs").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withArs) {
        runtimeOnly(libs.ars.nouveau) { isTransitive = false }
        runtimeOnly(libs.geckolib)
        runtimeOnly(libs.curios)
    }
    // Thaumaturge (All Rights Reserved) is optional (compat.thaumaturge, the essentia resource type); compiled against
    // only (the full jar: there is no api jar, and the void jar check names a content class), never bundled or copied.
    // With withThaumaturge=true it joins the dev runs with Lithostitched and Curios, which it requires (the essentia
    // bridge's conformance GameTests); never datagen or the jar.
    compileOnly(libs.thaumaturge) { isTransitive = false }
    val withThaumaturge = providers.gradleProperty("withThaumaturge").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withThaumaturge) {
        runtimeOnly(libs.thaumaturge) { isTransitive = false }
        runtimeOnly(libs.lithostitched)
        runtimeOnly(libs.curios)
    }
    // main sees common only as compileOnly (it loads through fml.modFolders); unit tests need it on their classpath.
    testImplementation(project(common.path))
    // The GameTest selector parsing (PortGameTests) is pure logic with unit tests.
    testImplementation(sourceSets["gametestShim"].output)
}

// Common's tests that need the game's registries (the legacy transfer bridge's, the saving shims') skip themselves in
// common's plain JUnit run and run here, inside FML. Common's test classes join this test source set's output, which
// ModDevGradle adds to the tested mod, so FML loads them in the game layer next to the code they test. Common's test
// resources stay out: their Platform service (the config outline) would replace NeoForge's in the mod.
evaluationDependsOn(common.path)
val commonTest = common.the<SourceSetContainer>()["test"]
sourceSets.test {
    output.dir(mapOf("builtBy" to common.tasks.named(commonTest.classesTaskName)), commonTest.java.destinationDirectory)
}
tasks.test {
    testClassesDirs += commonTest.output.classesDirs
    include("dev/silencebound/maxtech/lib/neoforge/**", "dev/silencebound/maxtech/lib/shim/transfer/bridge/legacy/**",
        "dev/silencebound/maxtech/lib/shim/saving/**", "dev/silencebound/maxtech/lib/shim/gametest/**",
        "dev/silencebound/maxtech/lib/gametest/**")
}

// The vendored transfer api is common's transferJar, nested; only Lib's legacy bridge stays in Lib's own jar.
tasks.jar {
    val transferRoot = "dev/silencebound/maxtech/lib/shim/transfer/"
    exclude { !it.isDirectory && it.path.startsWith(transferRoot) && !it.path.startsWith("${transferRoot}bridge/legacy/") }
    includeEmptyDirs = false
    from(common.files("NOTICE-transfer.md")) { into("META-INF") }
}

// The sources jar holds common's sources, the vendored transfer api's among them, so its licence travels with them.
tasks.named<Jar>("sourcesJar") {
    from(common.files("NOTICE-transfer.md", "LICENSE-transfer.txt")) { into("META-INF") }
    from(rootProject.files("LICENSE", "COPYING", "COPYING.LESSER")) { into("META-INF") }
}

// FML loads Lib and the nested transfer jar into one module layer, which refuses a package that both jars hold.
val checkTransferJar = tasks.register("checkTransferJar") {
    group = "verification"
    description = "Fails when Lib's jar and its nested transfer jar share a package."
    val libJar = tasks.jar.flatMap { it.archiveFile }
    inputs.file(libJar)
    doLast {
        val packages = { entries: Sequence<String> ->
            entries.filter { it.endsWith(".class") }.map { it.substringBeforeLast('/') }.toSet()
        }
        ZipFile(libJar.get().asFile).use { lib ->
            val nestedEntry = lib.entries().asSequence().single { it.name.contains("maxtech_lib-transfer") }
            val nested = ZipInputStream(lib.getInputStream(nestedEntry)).use { zip ->
                packages(generateSequence { zip.nextEntry }.map { it.name }.toList().asSequence())
            }
            val shared = packages(lib.entries().asSequence().map { it.name }) intersect nested
            if (shared.isNotEmpty()) {
                throw GradleException("Packages in both Lib's jar and the nested transfer jar: $shared")
            }
        }
    }
}
tasks.check { dependsOn(checkTransferJar) }

// Lib's whole public api (common's and this project's api source sets) as one Javadoc site for the docs site
// (scripts/wiki, /api/lib/). The vendored shim packages stay out; their types show as plain names.
tasks.register<Javadoc>("apiJavadoc") {
    group = "documentation"
    description = "Javadoc of Lib's public api for the docs site."
    val commonApi = common.the<SourceSetContainer>()["api"]
    val neoforgeApi = sourceSets["api"]
    source(commonApi.java, neoforgeApi.java)
    exclude("**/shim/**")
    classpath = files(commonApi.compileClasspath, commonApi.output, neoforgeApi.compileClasspath)
    setDestinationDir(layout.buildDirectory.dir("docs/apiJavadoc").get().asFile)
    title = "MaxTech Lib api"
    (options as StandardJavadocDocletOptions).apply {
        encoding = "UTF-8"
        addStringOption("Xdoclint:none", "-quiet")
        links("https://docs.oracle.com/en/java/javase/21/docs/api/")
    }
}
