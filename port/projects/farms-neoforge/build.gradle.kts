import java.util.Properties

// Farms' NeoForge side on 1.21.1 (port/farms-errors.md): main's source sets (main, gametest) from
// port/out/farms/neoforge, against the generated Lib's api only (main's usesLibApiOnly: both Lib api jars). Included
// with -PwithFarms=true. Runs: the GameTest server (Farms' tests on Lib), the client and the data run
// (port/generated/farms, as Lib's and Storage's).
plugins {
    `java-library`
    id("net.neoforged.moddev")
}

val gen = rootProject.file("out/farms/neoforge/src")
val common = project(":farms:common")
// Farms sorts before Lib, so Lib's projects are evaluated first (lib-neoforge reads lib-common's source sets).
evaluationDependsOn(":lib:common")
evaluationDependsOn(":lib:neoforge")
val lib = project(":lib:neoforge")
val libCommon = project(":lib:common")
val libApi = lib.extensions.getByType<SourceSetContainer>()["api"]
val libGametestShim = lib.extensions.getByType<SourceSetContainer>()["gametestShim"]

group = "dev.silencebound.maxtech.farms"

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
}
val gametest = sourceSets["gametest"]

configurations.named(gametest.compileOnlyConfigurationName) {
    extendsFrom(configurations.compileOnly.get())
}

dependencies {
    compileOnly(project(common.path))
    // Lib's two api jars, as main's: common's (modApi) and the NeoForge side's api source set.
    compileOnly(project(libCommon.path, "modApi"))
    compileOnly(libApi.output)
    "gametestImplementation"(sourceSets.main.get().output)
    // Lib's GameTest shims (shim.gametest: the 26.1 test registries, TestData, RegisterGameTestsEvent), as Storage's.
    "gametestCompileOnly"(libGametestShim.output)
    compileOnly(libs.jspecify)
    // Lib's jar brings GuideME at run time (bundled); Jade as in Lib's dev runs.
    "gametestRuntimeOnly"(libs.guideme)
    "gametestRuntimeOnly"(libs.jade.neoforge)
    runtimeOnly(libs.guideme)
    runtimeOnly(libs.jade.neoforge)
}

val mainProperties = Properties().apply { rootProject.file("../gradle.properties").reader().use { load(it) } }
val versionProperties = mapOf(
    "mod_version" to mainProperties.getProperty("farms_version") + "+mc1.21.1",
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

    mods {
        register("maxtech_lib") {
            sourceSet(lib.the<SourceSetContainer>()["main"])
            sourceSet(libApi)
            sourceSet(libGametestShim)
            sourceSet(libCommon.the<SourceSetContainer>()["main"])
            sourceSet(libCommon.the<SourceSetContainer>()["api"])
        }
        register("maxtech_farms") {
            sourceSet(sourceSets.main.get())
            sourceSet(gametest)
            sourceSet(common.the<SourceSetContainer>()["main"])
        }
    }

    runs {
        register("gameTestServer") {
            type = "gameTestServer"
            sourceSet = gametest
            // As Lib's: no per-test filter on 1.21.1; -Pgametest=<namespace> (default Farms').
            systemProperty("neoforge.enabledGameTestNamespaces",
                providers.gradleProperty("gametest").map { it.substringBefore(':') }.orElse("maxtech_farms").get())
            gameDirectory = rootProject.file("run/farms-$name")
        }
        register("client") {
            client()
            gameDirectory = rootProject.file("run/farms-$name")
            // -PquickPlay=<world> opens run/farms-client/saves/<world> straight from the start.
            providers.gradleProperty("quickPlay").orNull?.let { programArguments.addAll("--quickPlaySingleplayer", it) }
        }
        // The port's own datagen, as Lib's: 1.21.1's providers write 1.21.1 formats. Output is committed in
        // port/generated/farms and replaces main's 26.1 generated folder in farms-common's resources.
        register("data") {
            data()
            programArguments.addAll(
                "--mod", "maxtech_farms", "--all",
                "--output", rootProject.file("generated/farms/common/resources").absolutePath,
                "--existing", rootProject.file("out/farms/common/src/main/resources").absolutePath,
                "--existing", rootProject.file("out/lib/common/src/main/resources").absolutePath,
            )
            gameDirectory = rootProject.file("run/farms-$name")
        }
    }
}

evaluationDependsOn(common.path)

// 1.21.1's GameTest server reuses the world folder (Storage's build has the details); it goes before each run.
tasks.matching { it.name == "runGameTestServer" }.configureEach {
    val world = rootProject.file("run/farms-gameTestServer/world")
    doFirst { world.deleteRecursively() }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xmaxerrs", "100000", "-Xmaxwarns", "0"))
}

tasks.matching { it.name == "errorMapInputs" }.configureEach {
    dependsOn(":lib:common:apiJar", ":lib:neoforge:apiClasses", ":lib:neoforge:gametestShimClasses")
}

apply(from = rootProject.file("projects/error-map.gradle.kts"))
