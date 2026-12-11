import dev.silencebound.maxtech.gradle.CheckApiJavadoc
import dev.silencebound.maxtech.gradle.registerInternalApiCheck
import dev.silencebound.maxtech.gradle.CheckCommonImports
import dev.silencebound.maxtech.gradle.maxtechModId
import dev.silencebound.maxtech.gradle.modGroupName
import dev.silencebound.maxtech.gradle.usesLibApiOnly

plugins {
    id("maxtech.java")
    id("net.neoforged.moddev")
    `maven-publish`
}

val libs = the<VersionCatalogsExtension>().named("libs")
val modId = maxtechModId

version = providers.gradleProperty("${modGroupName}_version").get()

val apiSourceSet = sourceSets.create("api")

// Compiles against NeoForge so common can use its transfer, fluid and capability types (ADR-0002). Every other
// net.neoforged reference is reported by checkCommonImports.
neoForge {
    version = libs.findVersion("neoforge").get().requiredVersion
    addModdingDependenciesTo(apiSourceSet)
    // MDG only covers main by default; unit tests in common touch Minecraft types (BlockPos, Direction ...).
    addModdingDependenciesTo(sourceSets.test.get())
}

dependencies {
    api(apiSourceSet.output)
    "apiCompileOnly"(libs.findLibrary("jspecify").get())
    // A mod on Lib's api only (usesLibApiOnly) sees Lib through the api jar alone, in main, api and unit tests. At dev
    // runtime Lib is loaded as its own mod; in a pack it is Lib's jar.
    if (usesLibApiOnly) {
        val libApi = project(":lib:common", "modApi")
        compileOnly(libApi)
        "apiCompileOnly"(libApi)
        testImplementation(libApi)
    }
}

// Lib's test helpers for every mod's tests (lib.testing: the z-fighting checks), as Gradle test fixtures; never in a
// jar. Other mods take them without their dependencies, so Lib's main classes stay off an api-only mod's tests.
if (modGroupName == "lib") {
    pluginManager.apply("java-test-fixtures")
    val testFixtures = sourceSets["testFixtures"]
    neoForge.addModdingDependenciesTo(testFixtures)
    dependencies {
        testFixtures.compileOnlyConfigurationName(libs.findLibrary("jspecify").get())
    }
} else {
    dependencies {
        val libFixtures = testFixtures(project(":lib:common")) as ModuleDependency
        testImplementation(libFixtures.apply { isTransitive = false })
    }
}

// Api Javadoc (PRD 5.9, CLAUDE.md), api source set only; internals are documented where non-obvious. doclint reports
// malformed comments and broken links while compiling, and -Werror (maxtech.java) fails the build on them. Its
// "missing" group is off because it demands @param and @return on every method; checkApiJavadoc checks instead that
// every public type and member has a comment at all.
tasks.named<JavaCompile>(apiSourceSet.compileJavaTaskName) {
    // The compatibility layer (lib.shim, see maxtech.java) keeps upstream's Javadoc as it is.
    options.compilerArgs.addAll(listOf("-Xdoclint:all/protected", "-Xdoclint:-missing",
        "-Xdoclint/package:-dev.silencebound.maxtech.lib.shim.*,-dev.silencebound.maxtech.lib.neoforge.shim.*"))
}

val checkApiJavadoc = tasks.register<CheckApiJavadoc>("checkApiJavadoc") {
    projectDir = layout.projectDirectory
    sources.from(apiSourceSet.java.matching { exclude("**/shim/**") })
    marker = layout.buildDirectory.file("checkApiJavadoc/ok")
}

sourceSets.main {
    // neoforge runData writes here (CLAUDE.md: generated files land in common resources).
    resources.srcDir("src/generated/resources")
}

val apiJar = tasks.register<Jar>("apiJar") {
    group = "build"
    description = "Assembles the $modId-api jar."
    archiveBaseName = "$modId-api"
    from(apiSourceSet.output)
}

val apiSourcesJar = tasks.register<Jar>("apiSourcesJar") {
    group = "build"
    archiveBaseName = "$modId-api"
    archiveClassifier = "sources"
    from(apiSourceSet.allSource)
}

tasks.assemble {
    dependsOn(apiJar)
}

// Other mods compile against this, never against our internals: compileOnly(project(path, "modApi")).
configurations.consumable("modApi") {
    outgoing.artifact(apiJar)
}

publishing {
    publications.register<MavenPublication>("api") {
        // Project groups are per mod (see maxtech.java); the published API keeps one shared group.
        groupId = "dev.silencebound.maxtech"
        artifactId = "$modId-api"
        artifact(apiJar)
        artifact(apiSourcesJar)
    }
}

val checkCommonImports = tasks.register<CheckCommonImports>("checkCommonImports") {
    projectDir = layout.projectDirectory
    // The compatibility layer (<mod>.shim) stands in for NeoForge and Minecraft 26.1 types, so it names NeoForge.
    sources.from(sourceSets.matching { it.name != apiSourceSet.name }.map { it.java.matching { exclude("**/shim/**") } })
    apiSources.from(apiSourceSet.java.matching { exclude("**/shim/**") })
}

tasks.check {
    dependsOn(checkCommonImports, checkApiJavadoc)
}

// Storage and Farms must not call Lib's @ApiStatus.Internal api members (docs/api/lib-1.0.md, Checks).
registerInternalApiCheck()
