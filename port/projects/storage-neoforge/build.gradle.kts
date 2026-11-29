import java.util.Properties

// Storage's NeoForge side on 1.21.1 (port/storage-errors.md): main's source sets (main, gametest) from
// port/out/storage/neoforge, against the generated Lib. Included with -PwithStorage=true. Runs: the GameTest server
// (Storage's tests on Lib, without Lib's own tests), the client and the data run (port/generated/storage, as Lib's).
// Optional mods stay off as in main's default build; only those with a 1.21.1 line in the port's catalog (KubeJS, FTB
// Teams) are compiled against, so compat for JEI, REI, Curios, AE2, RS and FTB Library shows as missing packages.
plugins {
    `java-library`
    id("net.neoforged.moddev")
}

val gen = rootProject.file("out/storage/neoforge/src")
val common = project(":storage:common")
evaluationDependsOn(":lib:neoforge")
val libGametestShim = project(":lib:neoforge").extensions.getByType<SourceSetContainer>()["gametestShim"]

group = "dev.silencebound.maxtech.storage"

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

sourceSets {
    main {
        java.setSrcDirs(listOf(gen.resolve("main/java")))
        resources.setSrcDirs(listOf(gen.resolve("main/resources")))
    }
    create("gametest") {
        java.setSrcDirs(listOf(gen.resolve("gametest/java")))
        resources.setSrcDirs(listOf(gen.resolve("gametest/resources")))
    }
    // The port's own unit tests (shim/storage/neoforge/src/test), inside FML for the game's registries.
    test {
        java.setSrcDirs(listOf(gen.resolve("test/java")))
        resources.setSrcDirs(listOf(gen.resolve("test/resources")))
    }
}
val gametest = sourceSets["gametest"]

configurations.named(gametest.compileOnlyConfigurationName) {
    extendsFrom(configurations.compileOnly.get())
}

dependencies {
    compileOnly(project(common.path))
    compileOnly(project(":lib:neoforge"))
    compileOnly(project(":lib:common"))
    "gametestImplementation"(sourceSets.main.get().output)
    // Lib's GameTest shims (shim.gametest: the 26.1 test registries, TestData, RegisterGameTestsEvent), from their own
    // source set in Lib; Lib's GameTests themselves stay out of sight, as on main.
    "gametestCompileOnly"(libGametestShim.output)
    compileOnly(libs.jspecify)
    testCompileOnly(libs.jspecify)
    testImplementation(project(common.path))
    testImplementation(project(":lib:neoforge"))
    testImplementation(project(":lib:common"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
    // Lib's guide api and the guide_guideme_* GameTests name GuideME's types (bundled in Lib's jar on main).
    compileOnly(libs.guideme)
    compileOnly(libs.kubejs)
    compileOnly(libs.rhino)
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
}

val lib = project(":lib:neoforge")
val libCommon = project(":lib:common")

dependencies {
    // What Lib's jar brings at run time (bundled GuideME; Jade as in Lib's dev runs). Lib's and Storage's own classes
    // come from the mods' source sets below.
    "gametestRuntimeOnly"(libs.guideme)
    "gametestRuntimeOnly"(libs.jade.neoforge)
    runtimeOnly(libs.guideme)
    runtimeOnly(libs.jade.neoforge)
}

val mainProperties = Properties().apply { rootProject.file("../gradle.properties").reader().use { load(it) } }
val versionProperties = mapOf(
    "mod_version" to mainProperties.getProperty("storage_version") + "+mc1.21.1",
    "minecraft_version_range" to libs.versions.minecraft.range.get(),
    "neoforge_version_range" to libs.versions.neoforge.range.get(),
    "loader_version_range" to libs.versions.javafml.range.get(),
    "lib_version_range" to mainProperties.getProperty("lib_version_range"),
    "public_repo_url" to mainProperties.getProperty("public_repo_url"),
)

tasks.processResources {
    val properties = versionProperties
    inputs.properties(properties)
    filesMatching("META-INF/neoforge.mods.toml") {
        expand(properties)
    }
}

neoForge {
    version = libs.versions.neoforge.asProvider().get()
    addModdingDependenciesTo(gametest)
    addModdingDependenciesTo(sourceSets.test.get())
    // Storage's access transformer (shim FurnaceData), from the generated resources (not this project's src)
    accessTransformers.from(gen.resolve("main/resources/META-INF/accesstransformer.cfg"))

    mods {
        register("maxtech_lib") {
            sourceSet(lib.the<SourceSetContainer>()["main"])
            sourceSet(lib.the<SourceSetContainer>()["api"])
            sourceSet(libGametestShim)
            sourceSet(libCommon.the<SourceSetContainer>()["main"])
            sourceSet(libCommon.the<SourceSetContainer>()["api"])
        }
        register("maxtech_storage") {
            sourceSet(sourceSets.main.get())
            sourceSet(gametest)
            sourceSet(common.the<SourceSetContainer>()["main"])
            sourceSet(common.the<SourceSetContainer>()["api"])
        }
    }

    // JUnit inside FML (ModDevGradle's unit test support), as Lib's, so tests can bootstrap the game's registries.
    unitTest {
        enable()
        testedMod = mods["maxtech_storage"]
        loadedMods = setOf(mods["maxtech_lib"], mods["maxtech_storage"])
    }

    runs {
        register("gameTestServer") {
            type = "gameTestServer"
            sourceSet = gametest
            // As Lib's: no per-test filter on 1.21.1; -Pgametest=<namespace> (default Storage's).
            systemProperty("neoforge.enabledGameTestNamespaces",
                providers.gradleProperty("gametest").map { it.substringBefore(':') }.orElse("maxtech_storage").get())
            gameDirectory = rootProject.file("run/storage-$name")
        }
        register("client") {
            client()
            gameDirectory = rootProject.file("run/storage-$name")
            // -PquickPlay=<world> opens run/storage-client/saves/<world> straight from the start.
            providers.gradleProperty("quickPlay").orNull?.let { programArguments.addAll("--quickPlaySingleplayer", it) }
        }
        // The port's own datagen, as Lib's: 1.21.1's providers write 1.21.1 formats. Output is committed in
        // port/generated/storage and replaces main's 26.1 generated folder in storage-common's resources.
        register("data") {
            data()
            programArguments.addAll(
                "--mod", "maxtech_storage", "--all",
                "--output", rootProject.file("generated/storage/common/resources").absolutePath,
                "--existing", rootProject.file("out/storage/common/src/main/resources").absolutePath,
                "--existing", rootProject.file("out/lib/common/src/main/resources").absolutePath,
            )
            gameDirectory = rootProject.file("run/storage-$name")
        }
    }
}

evaluationDependsOn(common.path)

// 1.21.1's GameTest server reuses the world folder, so saved data (network names, teams) would leak from the last run
// into this one; 26.1's starts from a fresh world. The folder goes before each run.
tasks.matching { it.name == "runGameTestServer" }.configureEach {
    val world = rootProject.file("run/storage-gameTestServer/world")
    doFirst { world.deleteRecursively() }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xmaxerrs", "100000", "-Xmaxwarns", "0"))
}

tasks.matching { it.name == "errorMapInputs" }.configureEach {
    dependsOn(":lib:common:classes", ":lib:common:apiClasses", ":lib:neoforge:classes", ":lib:neoforge:apiClasses",
        ":lib:neoforge:gametestShimClasses")
}

apply(from = rootProject.file("projects/error-map.gradle.kts"))
