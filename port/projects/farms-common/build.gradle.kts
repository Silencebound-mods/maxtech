// Farms common on 1.21.1 (port/farms-errors.md): main's source sets (main, test) from the generated tree
// port/out/farms/common, against the generated Lib's api only, as main's usesLibApiOnly. Included with -PwithFarms=true.
plugins {
    `java-library`
    id("net.neoforged.moddev")
}

val gen = rootProject.file("out/farms/common/src")

group = "dev.silencebound.maxtech.farms"

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

sourceSets {
    main {
        java.setSrcDirs(listOf(gen.resolve("main/java")))
        // The port's runData output (farms-neoforge's data run), not main's 26.1 generated folder.
        resources.setSrcDirs(listOf(gen.resolve("main/resources"), rootProject.file("generated/farms/common/resources")))
    }
    test {
        java.setSrcDirs(listOf(gen.resolve("test/java")))
        resources.setSrcDirs(listOf(gen.resolve("test/resources")))
    }
}

neoForge {
    version = libs.versions.neoforge.asProvider().get()
    addModdingDependenciesTo(sourceSets.test.get())
}

dependencies {
    // As main's farms/common: Lib's api jar only (it holds the vendored transfer api and Lib's api shims).
    val libApi = project(":lib:common", "modApi")
    compileOnly(libApi)
    testImplementation(libApi)
    compileOnly(libs.jspecify)
    testCompileOnly(libs.jspecify)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xmaxerrs", "100000", "-Xmaxwarns", "0"))
}

// The error map compiles against Lib's api jar, so it is built first.
tasks.matching { it.name == "errorMapInputs" }.configureEach {
    dependsOn(":lib:common:apiJar")
}

// Common's tests in plain JUnit, as Lib's and Storage's (port/README.md).
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

apply(from = rootProject.file("projects/error-map.gradle.kts"))
