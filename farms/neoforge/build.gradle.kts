plugins {
    id("maxtech.neoforge")
}

dependencies {
    // JEI and REI are optional (compat.jei and compat.rei, the sampler upgrade pages); only their APIs are compiled against.
    compileOnly(libs.jei.common.api)
    compileOnly(libs.rei.neoforge)
    // JEI joins the dev runs only with withJei=true, to look at the mixer's recipe page (Lib's JEI plugin draws it);
    // never GameTest or datagen, never the jar.
    val withJei = providers.gradleProperty("withJei").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withJei) {
        runtimeOnly(libs.jei.neoforge)
    }
    // Jade joins the dev runs as in Lib's; never the jar.
    runtimeOnly(libs.jade.neoforge)
    // KubeJS and Rhino join the dev client, server and GameTest runs only with withKubeJs=true (or withKubeJS), to try
    // what a pack's scripts can do with Farms' research through Lib's bindings (the kubejs_* GameTests and their
    // scripts in src/gametest/kubejs; CI runs them in the `gametests (kubejs-farms)` job). Farms has no compat code
    // for it: never datagen, never the jar, never a hard dependency.
    val withKubeJs = (providers.gradleProperty("withKubeJs").orElse(providers.gradleProperty("withKubeJS")))
        .map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withKubeJs) {
        runtimeOnly(libs.kubejs)
        runtimeOnly(libs.rhino)
    }
    // Unit tests run inside FML with Lib and Farms loaded; they compile against Farms' common and Lib's api.
    testImplementation(project(":farms:common"))
    // modApi, not the plain project dependency Storage uses: Farms sees Lib's public api only (farms/CLAUDE.md).
    testImplementation(project(":lib:common", "modApi"))
    testImplementation(project(":lib:neoforge", "modApi"))
}

// The kubejs_* GameTests' scripts go into the GameTest server's game folder before a run with KubeJS; KubeJS reads
// startup scripts while it is constructed, so they must be there before the game starts. Without KubeJS the folder is
// left alone (nothing reads it).
val kubeJsGameTests = (providers.gradleProperty("withKubeJs").orElse(providers.gradleProperty("withKubeJS")))
    .map { it.trim().toBoolean() }.getOrElse(false)
if (kubeJsGameTests) {
    val scripts = file("src/gametest/kubejs")
    val target = rootProject.layout.projectDirectory.dir("runs/farms-neoforge/gameTestServer/kubejs").asFile
    tasks.matching { it.name == "runGameTestServer" }.configureEach {
        doFirst {
            for (folder in listOf("startup_scripts", "server_scripts")) {
                target.resolve(folder).deleteRecursively()
            }
            scripts.copyRecursively(target, overwrite = true)
        }
    }
}

// The dev client knows where Farms' vat size tags live, for /maxtech_farms vat_sizes (VatSizeTool, dev only), which
// measures the vanilla mobs' models and writes the tags there. -PmeasureVatSizes=true runs it on its own once a world
// is open and quits; -PquickPlay=<world> opens runs/farms-neoforge/client/saves/<world> straight from the start.
neoForge {
    runs.named("client") {
        systemProperty("maxtech_farms.vatSizesOut",
            rootProject.file("farms/common/src/main/resources/data/maxtech_farms/tags/entity_type/vat_size").absolutePath)
        if (providers.gradleProperty("measureVatSizes").map { it.trim().toBoolean() }.getOrElse(false)) {
            systemProperty("maxtech_farms.measureVatSizes", "true")
        }
        providers.gradleProperty("quickPlay").orNull?.let { programArguments.addAll("--quickPlaySingleplayer", it) }
    }
}
