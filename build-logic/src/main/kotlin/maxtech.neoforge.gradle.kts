import dev.silencebound.maxtech.gradle.CheckApiJavadoc
import dev.silencebound.maxtech.gradle.registerInternalApiCheck
import dev.silencebound.maxtech.gradle.GAMETEST_SHIM
import dev.silencebound.maxtech.gradle.MaxtechNeoForgeExtension
import dev.silencebound.maxtech.gradle.hasNeoForgeApi
import dev.silencebound.maxtech.gradle.maxtechModId
import dev.silencebound.maxtech.gradle.modGroupName
import dev.silencebound.maxtech.gradle.runDirectory
import dev.silencebound.maxtech.gradle.usesLibApiOnly

plugins {
    id("maxtech.java")
    id("net.neoforged.moddev")
}

val libs = the<VersionCatalogsExtension>().named("libs")
val modId = maxtechModId

version = providers.gradleProperty("${modGroupName}_version").get()
base.archivesName = modId

val maxtech = extensions.create<MaxtechNeoForgeExtension>("maxtech", project)
val common = maxtech.commonProject(project.parent!!.path)

// GameTests (CLAUDE.md, Testing). Loaded as part of this project's mod in dev runs, never packed into the jar.
val gametest = sourceSets.create("gametest")

// Lib's GameTest compatibility layer (lib.shim.gametest: 26.1's test registries, TestData, RegisterGameTestsEvent on
// 1.21.1's GameTest framework) and Lib's GameTest-only helpers for every mod (lib.gametest: the chunk reload watch) are a
// source set of their own inside Lib's GameTest folder, so other mods' GameTests compile against them without seeing
// Lib's GameTests; it is part of Lib's mod in every dev run (MaxtechNeoForgeExtension) and never in a jar.
val gametestShimPackages =
    arrayOf("dev/silencebound/maxtech/lib/shim/gametest/**", "dev/silencebound/maxtech/lib/gametest/**")
val gametestShim = if (modGroupName == "lib") {
    sourceSets.create(GAMETEST_SHIM) {
        java.setSrcDirs(listOf(file("src/gametest/java")))
        java.include(*gametestShimPackages)
        resources.setSrcDirs(emptyList<File>())
    }.also { gametest.java.exclude(*gametestShimPackages) }
} else {
    null
}

for (set in listOfNotNull(gametest, gametestShim)) {
    configurations.named(set.compileOnlyConfigurationName) {
        extendsFrom(configurations.compileOnly.get())
    }
}

dependencies {
    // compileOnly: at dev runtime common is loaded as part of the mod through fml.modFolders (ADR-0001).
    compileOnly(project(common.path))
    "gametestImplementation"(sourceSets.main.get().output)
    if (gametestShim != null) {
        "gametestImplementation"(gametestShim.output)
    } else {
        val libNeoForge = evaluationDependsOn(":lib:neoforge")
        "gametestCompileOnly"(libNeoForge.extensions.getByType<SourceSetContainer>()[GAMETEST_SHIM].output)
    }
}

// A NeoForge-side public api (hasNeoForgeApi, Lib only so far): types an addon needs that name NeoForge classes,
// which common's api must not (ADR-0002); client-only vanilla packages may live in common's api (ADR-0016). It
// compiles against the mod's common api and NeoForge only, never against common main or this project's main, so a
// use of the mod's internals fails to compile (checkCommonImports does not run here). Main, GameTests and unit tests
// see it; it is part of the mod jar and of dev runs, and is also built as its own jar.
val neoforgeApi = if (hasNeoForgeApi) sourceSets.create("api") else null

if (neoforgeApi != null) {
    dependencies {
        neoforgeApi.compileOnlyConfigurationName(project(common.path, "modApi"))
        neoforgeApi.compileOnlyConfigurationName(libs.findLibrary("jspecify").get())
        // compileOnlyApi, so mods compiling against this one (Storage) see the api too; at dev runtime the api is part
        // of the mod's folders (MaxtechNeoForgeExtension).
        compileOnlyApi(neoforgeApi.output)
        testImplementation(neoforgeApi.output)
    }

    // Same Javadoc rules as common's api (maxtech.common).
    tasks.named<JavaCompile>(neoforgeApi.compileJavaTaskName) {
        options.compilerArgs.addAll(listOf("-Xdoclint:all/protected", "-Xdoclint:-missing",
            "-Xdoclint/package:-dev.silencebound.maxtech.lib.shim.*,-dev.silencebound.maxtech.lib.neoforge.shim.*"))
    }

    val checkApiJavadoc = tasks.register<CheckApiJavadoc>("checkApiJavadoc") {
        projectDir = layout.projectDirectory
        sources.from(neoforgeApi.java.matching { exclude("**/shim/**") })
        marker = layout.buildDirectory.file("checkApiJavadoc/ok")
    }

    tasks.check {
        dependsOn(checkApiJavadoc)
    }

    val apiJar = tasks.register<Jar>("apiJar") {
        group = "build"
        description = "Assembles the $modId-neoforge-api jar."
        archiveBaseName = "$modId-neoforge-api"
        from(neoforgeApi.output)
    }

    val apiSourcesJar = tasks.register<Jar>("apiSourcesJar") {
        group = "build"
        archiveBaseName = "$modId-neoforge-api"
        archiveClassifier = "sources"
        from(neoforgeApi.allSource)
    }

    tasks.assemble {
        dependsOn(apiJar)
    }

    // Addons compile against this next to common's api: compileOnly(project(":<mod>:neoforge", "modApi")).
    configurations.consumable("modApi") {
        outgoing.artifact(apiJar)
    }

    pluginManager.apply("maven-publish")
    extensions.configure<PublishingExtension> {
        publications.register<MavenPublication>("api") {
            // The shared group of the published APIs (maxtech.common).
            groupId = "dev.silencebound.maxtech"
            artifactId = "$modId-neoforge-api"
            artifact(apiJar)
            artifact(apiSourcesJar)
        }
    }
}

neoForge {
    version = libs.findVersion("neoforge").get().requiredVersion
    addModdingDependenciesTo(gametest)
    gametestShim?.let { addModdingDependenciesTo(it) }
    neoforgeApi?.let { addModdingDependenciesTo(it) }

    runs {
        register("client") {
            client()
        }
        register("server") {
            server()
            programArgument("--nogui")
        }
        register("gameTestServer") {
            type = "gameTestServer"
            // -Pgametest=<selector> picks tests like 26.1's `--tests`: a comma list of `<namespace>[:<glob>]`
            // (`maxtech_storage:ae2_*,maxtech_storage:showcase_bridge_ae2`). 1.21.1's GameTest server has no test
            // filter of its own, so the namespaces go to NeoForge's neoforge.enabledGameTestNamespaces (GameTestHooks)
            // and the whole selector to Lib's GameTest shim (PortGameTests), which registers only the matching tests.
            // Without it a mod's run has its own namespace's tests only.
            val selector = providers.gradleProperty("gametest").orNull
            systemProperty("neoforge.enabledGameTestNamespaces", selector
                ?.split(',')?.map { it.trim().substringBefore(':') }?.filter { it.isNotEmpty() }?.distinct()
                ?.joinToString(",") ?: modId)
            selector?.let { systemProperty("maxtech_lib.gametestSelector", it) }
            // -Pgametest.jfr=<file.jfr> records a Java Flight Recording of the run for profiling (the perf skill).
            jvmArguments.addAll(providers.gradleProperty("gametest.jfr")
                .map { listOf("-XX:StartFlightRecording=settings=profile,filename=$it") }
                .orElse(emptyList()))
        }
        register("data") {
            data()
            programArguments.addAll(
                "--mod", modId, "--all",
                "--output", common.file("src/generated/resources").absolutePath,
                "--existing", common.file("src/main/resources").absolutePath,
            )
            // Other mods' models name Lib's textures; 1.21.1's ExistingFileHelper checks that they exist.
            if (modGroupName != "lib") {
                programArguments.addAll("--existing", rootProject.file("lib/common/src/main/resources").absolutePath)
            }
        }
        configureEach {
            // MDG's default is "<project name> - <Run>", and every mod's project is called "neoforge".
            ideName.convention("${modGroupName.replaceFirstChar { it.uppercase() }} ${name.replaceFirstChar { it.uppercase() }}")
            gameDirectory = runDirectory(name)
            logLevel = org.slf4j.event.Level.INFO
        }
    }
}

// 1.21.1's GameTest server reuses its world folder, so saved data (network names, teams) would leak from the last run
// into the next; the folder goes before each run.
tasks.matching { it.name == "runGameTestServer" }.configureEach {
    val world = runDirectory("gameTestServer").dir("world").asFile
    doFirst { world.deleteRecursively() }
}

// Every other mod builds on Lib, so every run loads it and every neoforge project compiles against Lib's
// loader glue (datagen helpers, the Platform implementation's lookups). compileOnly: at dev runtime lib/neoforge is
// loaded as the Lib mod, and in a pack it is Lib's jar.
// A mod on Lib's api only compiles against the api jars instead, so a use of Lib's internals fails to compile; its
// neoforge project also sees Lib's NeoForge-side api, its common project does not (maxtech.common).
if (modGroupName != "lib") {
    maxtech.loadMod(":lib")
    dependencies {
        if (usesLibApiOnly) {
            compileOnly(project(":lib:common", "modApi"))
            compileOnly(project(":lib:neoforge", "modApi"))
        } else {
            compileOnly(project(":lib:neoforge"))
        }
        // GuideME is Lib's required dependency, bundled in Lib's jar; in dev runs it is a plain jar on the classpath.
        runtimeOnly(libs.findLibrary("guideme").get())
    }
}

// ---- Guides (lib.neoforge.api.guide.Guides) ------------------------------------------------------------------------
// A mod with pages under assets/<modid>/guides/<modid>/guide gets guide hot reload in runClient: GuideME reads the
// pages from the source folder and reloads a page as soon as its file is saved. GuideME 21.1 has no website export,
// so there is no guide website task on 1.21.1.
val guidePages = common.file("src/main/resources/assets/$modId/guides/$modId/guide")
if (guidePages.isDirectory) {
    neoForge.runs.named("client") {
        systemProperty("guideme.$modId.guide.sources", guidePages.absolutePath)
    }
}
// ---- end guides ----------------------------------------------------------------------------------------------------
maxtech.loadMod(project.parent!!.path)
neoForge.mods.named(modId) {
    sourceSet(gametest)
}

// Lib's test helpers (maxtech.common), plus the ones that need the game's render classes in lib/neoforge's test
// fixtures (lib.neoforge.testing). FML loads unit test classes in the game layer as part of the tested mod, which did
// not see them as a plain test dependency, so their classes join this project's test output (the mod) instead.
if (modGroupName == "lib") {
    pluginManager.apply("java-test-fixtures")
    val testFixtures = sourceSets["testFixtures"]
    neoForge.addModdingDependenciesTo(testFixtures)
    dependencies {
        testFixtures.apiConfigurationName(testFixtures(project(common.path)))
        testFixtures.compileOnlyConfigurationName(libs.findLibrary("jspecify").get())
    }
}
for (path in listOf(":lib:common", ":lib:neoforge")) {
    val owner = if (path == project.path) project else evaluationDependsOn(path)
    val fixtures = owner.extensions.getByType<SourceSetContainer>()["testFixtures"]
    sourceSets.test {
        output.dir(mapOf("builtBy" to owner.tasks.named(fixtures.classesTaskName)), fixtures.java.destinationDirectory)
    }
    dependencies {
        testCompileOnly(fixtures.output)
    }
}

// JUnit inside FML (ModDevGradle's unit tests), so unit tests can bootstrap the game's registries, which NeoForge 21.1
// cannot do in plain JUnit.
neoForge.unitTest {
    enable()
    testedMod = neoForge.mods[modId]
}

// The GameTest source set is part of the mod in every dev run, so every run must compile it first; otherwise a client
// run loads stale GameTest classes compiled against old main code (NoSuchFieldError at startup).
tasks.matching { it.name.startsWith("run") || (it.name.startsWith("prepare") && it.name.endsWith("Run")) }.configureEach {
    dependsOn(tasks.named(gametest.classesTaskName))
}

// Keep GameTest code under Error Prone/NullAway even when only `build` runs.
tasks.check {
    dependsOn(tasks.named(gametest.classesTaskName))
}

// The LGPL requires the license texts to travel with the binaries.
val licenseFiles = rootProject.files("LICENSE", "COPYING", "COPYING.LESSER")

tasks.jar {
    from(maxtech.sourceSetsOf(common).map { it.output })
    neoforgeApi?.let { from(it.output) }
    from(licenseFiles) { into("META-INF") }
}

tasks.named<Jar>("sourcesJar") {
    from(maxtech.sourceSetsOf(common).map { it.allSource })
    neoforgeApi?.let { from(it.allSource) }
}

val versionProperties = mapOf(
    "mod_version" to version.toString(),
    "minecraft_version_range" to libs.findVersion("minecraft-range").get().requiredVersion,
    "neoforge_version_range" to libs.findVersion("neoforge-range").get().requiredVersion,
    "loader_version_range" to libs.findVersion("javafml-range").get().requiredVersion,
    "lib_version_range" to providers.gradleProperty("lib_version_range").get(),
    "public_repo_url" to providers.gradleProperty("public_repo_url").get(),
)

tasks.processResources {
    // A local copy, so the action below captures a plain map instead of the script (configuration cache).
    val properties = versionProperties
    inputs.properties(properties)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(properties)
    }
}

// Storage and Farms must not call Lib's @ApiStatus.Internal api members (docs/api/lib-1.0.md, Checks).
registerInternalApiCheck()
