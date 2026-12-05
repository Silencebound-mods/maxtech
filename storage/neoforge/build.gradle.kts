plugins {
    id("maxtech.neoforge")
}

/**
 * An optional machine-recipe mod: [mod] is compiled against (without its dependencies); with the Gradle property [flag]
 * set to true it joins the dev client, server and GameTest runs with the [libraries] it requires. Never datagen or the
 * jar.
 */
fun machineRecipeMod(flag: String, mod: String, vararg libraries: String) {
    dependencies.add("compileOnly", dependencies.create(mod).apply { (this as ModuleDependency).isTransitive = false })
    // Some mods' recipe classes extend types of libraries nested in their jar (Ender IO's EnderCore); javac needs them.
    val jar = configurations.detachedConfiguration(dependencies.create(mod)).apply { isTransitive = false }
    dependencies.add("compileOnly", files(provider {
        zipTree(jar.singleFile).matching { include("META-INF/jarjar/*.jar") }.files
    }))
    val enabled = providers.gradleProperty(flag).map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (enabled) {
        dependencies.add("runtimeOnly", dependencies.create(mod).apply { (this as ModuleDependency).isTransitive = false })
        for (library in libraries) {
            dependencies.add("runtimeOnly", dependencies.create(library).apply {
                (this as ModuleDependency).isTransitive = false
            })
        }
    }
}

dependencies {
    // GuideME (bundled in Lib's jar) draws Storage's guide through lib.neoforge.api.guide.Guides. The guide_guideme_*
    // GameTests parse the pages with GuideME's own parser; at runtime Lib's GuideME is there.
    compileOnly(libs.guideme)
    "gametestCompileOnly"(libs.guideme)
    // JEI is optional (compat.jei, the terminal's search sync); only its API is compiled against.
    compileOnly(libs.jei.common.api)
    // REI is optional (compat.rei); only its API is compiled against. Its NeoForge jar also holds the default plugin and
    // the @REIPluginClient annotation.
    compileOnly(libs.rei.neoforge)
    // KubeJS (LGPL-3.0) is optional (compat.kubejs: machine recipe schemas, logic script events and node types);
    // compiled against only, never bundled.
    compileOnly(libs.kubejs)
    compileOnly(libs.rhino)
    // KubeJS and Rhino (with the Better Advanced Tooltips their POM brings) join the dev client, server and GameTest
    // runs only with withKubeJs=true (or withKubeJS); never datagen or the jar. With it a GameTest run gets the
    // kubejs_* tests and their scripts (src/gametest/kubejs, copied into the run's game folder below); CI runs them in
    // the `gametests (kubejs)` job. Without it the compat is tested through recorders.
    val withKubeJs = (providers.gradleProperty("withKubeJs").orElse(providers.gradleProperty("withKubeJS")))
        .map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withKubeJs) {
        runtimeOnly(libs.kubejs)
        runtimeOnly(libs.rhino)
    }
    // FTB Teams is compiled against only, as Lib's optional compat; Storage's own compat package for it is not on
    // 1.21.1 yet, so it does not join its dev runs.
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    // FTB Quests is optional (compat.ftbquests: network and research tasks, a research reward); compiled against only
    // with FTB Library, never bundled (All Rights Reserved). It joins the dev client and server only with
    // withFtbQuests=true, with what its POM brings (FTB Library, FTB Teams, Architectury), for trying the tasks by hand;
    // never GameTest, datagen or the jar. The tasks' logic is tested through QuestProgress's sink instead.
    compileOnly(libs.ftb.quests.neoforge) { isTransitive = false }
    compileOnly(libs.ftb.library.neoforge) { isTransitive = false }
    val withFtbQuests = providers.gradleProperty("withFtbQuests").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withFtbQuests) {
        runtimeOnly(libs.ftb.quests.neoforge)
        // FTB Quests' POM asks for an older FTB Teams than Lib's optional range; the one Lib compiles against wins.
        runtimeOnly(libs.ftb.teams.neoforge)
    }
    // Curios is optional (compat.curios: gadgets in accessory slots); compiled against only, never bundled. It joins the
    // dev runs only with withCurios=true, for trying the gadgets in its slots by hand and for the curios_* GameTests
    // (-PwithCurios=true; -Pgametest=maxtech_storage:curios_* runs only those); never the jar, datagen or CI.
    compileOnly(libs.curios)
    val withCurios = providers.gradleProperty("withCurios").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withCurios) {
        runtimeOnly(libs.curios)
    }
    // Polymorph (LGPL-3.0) is optional (compat.polymorph: its recipe selector on the crafting terminal and tablet);
    // compiled against only, never bundled. It joins the dev client, server and GameTest runs only with
    // withPolymorph=true; never datagen or the jar.
    compileOnly(libs.polymorph)
    val withPolymorph = providers.gradleProperty("withPolymorph").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withPolymorph) {
        runtimeOnly(libs.polymorph)
    }
    // Construction Wands Revived (MIT) is optional (compat.constructionwand: wands take from a carried pocket uplink's
    // network); compiled against only, never bundled. From Modrinth's maven by version id (4.2.2 for 1.21.1). It joins
    // the dev client, server and GameTest runs with withConstructionWand=true (the builder_wand_* GameTests); never
    // datagen or the jar.
    val constructionWand = "maven.modrinth:construction-wands-revived:wYnj2tM3"
    compileOnly(constructionWand)
    val withConstructionWand =
        providers.gradleProperty("withConstructionWand").map { it.trim().toBoolean() }.getOrElse(false) &&
            gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withConstructionWand) {
        runtimeOnly(constructionWand)
    }
    // Building Gadgets 2 (MIT) is optional (compat.buildinggadgets); published on CurseForge only, so from CurseMaven
    // (project 298187, file 9310471 = 21.1.1 for 1.21.1). Main code uses none of its classes; the GameTests compile
    // against it to drive its own item sourcing. It joins the dev runs with withBuildingGadgets=true (the
    // builder_gadget_* GameTests); never datagen or the jar.
    val buildingGadgets = "curse.maven:building-gadgets-298187:9310471"
    "gametestCompileOnly"(buildingGadgets)
    val withBuildingGadgets =
        providers.gradleProperty("withBuildingGadgets").map { it.trim().toBoolean() }.getOrElse(false) &&
            gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withBuildingGadgets) {
        runtimeOnly(buildingGadgets)
    }
    // JEI and Jade join the dev runs (JEI not with withRei or withEmi); never the jar.
    // With withRei=true, REI (plus the Architectury and Cloth Config it requires) replaces JEI in the dev runs, since two
    // viewers would draw their overlays over each other. Never GameTest or datagen, never the jar.
    val withRei = providers.gradleProperty("withRei").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withRei) {
        runtimeOnly(libs.rei.neoforge)
        runtimeOnly(libs.architectury.neoforge)
        runtimeOnly(libs.cloth.config.neoforge)
    } else if (!providers.gradleProperty("withEmi").map { it.trim().toBoolean() }.getOrElse(false)) {
        // withEmi=true leaves JEI out too: EMI would load JEI's plugins a second time through its JEI bridge.
        runtimeOnly(libs.jei.neoforge)
    }
    runtimeOnly(libs.jade.neoforge)
    // Applied Energistics 2 (LGPL-3.0) is optional (compat.ae2, the network bridge's AE2 side); compiled against only,
    // never bundled. From Maven Central, where AE2 publishes. The full jar, not the api classifier: the ae2_* GameTests
    // build an AE2 grid from its block entities. With withAe2=true it joins the dev client, server and GameTest runs
    // (-PwithAe2=true); its POM's GuideME (21.1.1) resolves to Lib's newer one. Never datagen or the jar.
    val ae2 = "org.appliedenergistics:appliedenergistics2:19.2.20"
    compileOnly(ae2) { isTransitive = false }
    val withAe2 = providers.gradleProperty("withAe2").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withAe2) {
        runtimeOnly(ae2)
    }
    // Refined Storage is optional (compat.refinedstorage, the network bridge; MIT). RS publishes no public maven, so this
    // is its NeoForge mod jar from Modrinth's maven, by version id (lHHiI26k = refinedstorage-neoforge-2.0.9 for
    // 1.21.1; the plain version number is shared with the Fabric file). Compiled against only, never bundled. It joins
    // the dev runs only with withRs=true (or withRS), for bridging by hand and for the rs_* GameTests; never the jar or
    // datagen. CI runs the bridge GameTests in steps of their own (nightly, and on PRs touching the bridge); the plain
    // suite tests the bridge through a fake.
    val refinedStorage = "maven.modrinth:refined-storage:lHHiI26k"
    compileOnly(refinedStorage)
    // RS's API types carry @API(status = ...) from apiguardian; without the annotation class javac warns, and -Werror
    // fails the build.
    compileOnly("org.apiguardian:apiguardian-api:1.1.2")
    val withRs = (providers.gradleProperty("withRs").orElse(providers.gradleProperty("withRS")))
        .map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withRs) {
        runtimeOnly(refinedStorage)
    }
    // CC: Tweaked is optional (compat.computercraft, the computer peripheral); its API is compiled against only, never
    // bundled. The mod itself joins the dev client, server and GameTest runs only with withCc=true (-PwithCc=true runs
    // the cc_* GameTests, with Storage's whole suite unless -Pgametest selects them); never the jar or datagen.
    compileOnly(libs.cc.tweaked.api)
    val withCc = providers.gradleProperty("withCc").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withCc) {
        runtimeOnly(libs.cc.tweaked)
    }
    // Mekanism (MIT) is optional: Lib's compat.mekanism registers the chemical kind, and Storage's chemical cells
    // (compat.mekanism) find it by id; only their radioactivity check compiles against Mekanism's api jar, never
    // bundled. The mod joins the dev client,
    // server and GameTest runs only with withMekanism=true (-PwithMekanism=true runs the mekanism_* GameTests, with
    // Storage's whole suite unless -Pgametest selects them); never the jar or datagen.
    val withMekanism = providers.gradleProperty("withMekanism").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    compileOnly(variantOf(libs.mekanism) { classifier("api") })
    if (withMekanism) {
        runtimeOnly(libs.mekanism)
    }
    // Ars Nouveau (GPL) is optional: Lib's compat.arsnouveau registers the Source type, and Storage's Source cells
    // (compat.arsnouveau) find it by id and compile against nothing of Ars. The mod, with GeckoLib and Curios which it
    // requires, joins the dev client, server and GameTest runs only with withArs=true (the ars_* GameTests, with
    // Storage's whole suite); never the jar or datagen.
    val withArs = providers.gradleProperty("withArs").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withArs) {
        runtimeOnly(libs.ars.nouveau) { isTransitive = false }
        runtimeOnly(libs.geckolib)
        runtimeOnly(libs.curios)
    }
    // Thaumaturge (All Rights Reserved) is optional: Lib's compat.thaumaturge registers the essentia type, and Storage's
    // essentia cells (compat.thaumaturge) find it by id and compile against nothing of it. The mod, with Lithostitched
    // and Curios which it requires, joins the dev client, server and GameTest runs only with withThaumaturge=true (the
    // thaumaturge_* GameTests, with Storage's whole suite); never the jar or datagen.
    val withThaumaturge = providers.gradleProperty("withThaumaturge").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withThaumaturge) {
        runtimeOnly(libs.thaumaturge) { isTransitive = false }
        runtimeOnly(libs.lithostitched)
        runtimeOnly(libs.curios)
    }
    // Create is optional (compat.create, the network stock link; Create Mod License): its NeoForge jar from Modrinth's
    // maven, compiled against only, never bundled. The jar carries Flywheel, Ponder and Registrate as jar-in-jar. It
    // joins the dev client, server and GameTest runs only with withCreate=true (-PwithCreate=true runs the create_*
    // GameTests, with Storage's whole suite unless -Pgametest selects them); never the jar or datagen.
    // Create's API names Ponder's catnip types (BlockFace), which ship only nested in its jar, so the compile classpath
    // takes the nested jars from the resolved Create jar.
    val create = "maven.modrinth:create:6.0.10+mc1.21.1"
    val createJar = configurations.detachedConfiguration(dependencies.create(create)).apply { isTransitive = false }
    compileOnly(create) { isTransitive = false }
    compileOnly(files(provider {
        zipTree(createJar.singleFile).matching { include("META-INF/jarjar/*.jar") }.files
    }))
    val withCreate = providers.gradleProperty("withCreate").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withCreate) {
        runtimeOnly(create) { isTransitive = false }
    }
    // EMI (MIT) is optional (compat.emi: recipe transfer, ghost-item drag); compiled against only, never bundled. From
    // Modrinth's maven, by version id (5sIPA1To = emi 1.1.24+1.21.1+neoforge). It replaces JEI in the dev runs with
    // withEmi=true; never GameTest, datagen or the jar.
    val emi = "maven.modrinth:emi:5sIPA1To"
    compileOnly(emi)
    // The conversion of EMI recipes to Storage's transfers is a unit test (compat.emi); EMI loads there as plain classes.
    testImplementation(emi)
    val withEmi = providers.gradleProperty("withEmi").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withEmi) {
        runtimeOnly(emi)
    }
    // Functional Storage (MIT; Titanium, its library, too) and Sophisticated Storage (all rights reserved) are tested
    // against by the storage-bus GameTests (functional_*, sophisticated_*). Functional Storage's classes are compiled
    // against for the tests only; Sophisticated's never are (its tests reach it through registries, capabilities and
    // reflection). With withFunctionalStorage=true or withSophisticated=true (each brings its library) the mods join the
    // dev client, server and GameTest runs; without -Pgametest such a run is Storage's whole suite with the mod
    // loaded. Never datagen or the jar.
    "gametestCompileOnly"("maven.modrinth:functional-storage:FWnouoF2")
    "gametestCompileOnly"("maven.modrinth:titanium:fsFYHbBa")
    val withFunctionalStorage = providers.gradleProperty("withFunctionalStorage").map { it.trim().toBoolean() }
        .getOrElse(false) && gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withFunctionalStorage) {
        runtimeOnly("maven.modrinth:functional-storage:FWnouoF2")
        runtimeOnly("maven.modrinth:titanium:fsFYHbBa")
    }
    val withSophisticated = providers.gradleProperty("withSophisticated").map { it.trim().toBoolean() }
        .getOrElse(false) && gradle.startParameter.taskNames.none { it.contains("runData") }
    if (withSophisticated) {
        runtimeOnly("maven.modrinth:sophisticated-storage:Nvhhh8x5")
        runtimeOnly("maven.modrinth:sophisticated-core:rgBL8ySN")
        // The backpack block is the third thing the bus tests need: it must stay out of the network.
        runtimeOnly("maven.modrinth:sophisticated-backpacks:8YikAvYD")
    }
    // Machine-recipe mods for the Recipe Book's auto-detection (compat.<modid>.*Detect: which blocks run which recipe
    // types and how those recipes read). Each is compiled against only, from Modrinth's maven by version id, never
    // bundled, and joins the dev client, server and GameTest runs only with its with<Mod>=true flag (the
    // <mod>_detect_* GameTests, with Storage's whole suite unless -Pgametest selects them), bringing the
    // libraries it requires; never datagen or the jar. Some send their own payloads to joining players (Titanium for
    // Industrial Foregoing, Mystical Agriculture), which fails the 19 GameTests that join a mock player, and with Ender
    // IO a mock player changing dimension crashes the server (enderio:sync_travel_data); only the detect tests count in
    // such runs.
    machineRecipeMod("withFarmersDelight", "maven.modrinth:farmers-delight:XTVZDOol") // 1.21.1-1.3.4, MIT
    machineRecipeMod(
        "withIndustrialForegoing",
        "maven.modrinth:industrial-foregoing:6gPw1w5Z", // 1.21-3.6.40, MIT
        "maven.modrinth:titanium:fsFYHbBa",
    )
    // PneumaticCraft: Repressurized is GPL-3.0: compiled against only, nothing copied.
    machineRecipeMod("withPneumaticCraft", "maven.modrinth:pneumaticcraft-repressurized:C6xCLJPt") // 8.2.24, GPL-3.0
    machineRecipeMod("withEnderIo", "maven.modrinth:enderio:dwJgjnxp") // 8.2.14-beta, Unlicense; EnderCore nested
    // Oritech's recipes hold Architectury fluid stacks, so Architectury is compiled against too. Athena is client only.
    compileOnly(libs.architectury.neoforge) { isTransitive = false }
    machineRecipeMod(
        "withOritech",
        "maven.modrinth:oritech:tFKESmg1", // 1.2.14, CC0
        "dev.architectury:architectury-neoforge:13.0.6",
        "maven.modrinth:geckolib:k7D9pAsm",
        "maven.modrinth:athena-ctm:dJgL278E",
    )
    machineRecipeMod("withActuallyAdditions", "maven.modrinth:actually-additions:iNeJmgFj") // 1.3.26, MIT
    // Immersive Engineering: Blu's License of Common Sense, which allows addons; compiled against only, nothing copied.
    machineRecipeMod("withImmersiveEngineering", "maven.modrinth:immersiveengineering:uNRARSH2") // 12.4.2-194
    // Mystical Agriculture's compat names none of its classes; the jar is on the compile classpath like the others.
    machineRecipeMod(
        "withMysticalAgriculture",
        "maven.modrinth:mystical-agriculture:4Wc9oVPI", // 8.0.29, MIT
        "maven.modrinth:cucumber:8421rqFF",
    )
    // Modern Industrialization needs GuideME, which Lib's jar brings; Grand Power is nested in its jar.
    machineRecipeMod("withModernIndustrialization", "maven.modrinth:modern-industrialization:RlOkEiCK") // 2.5.14, MIT
    // Unit tests run inside FML with both mods loaded; they compile against both.
    testImplementation(project(":storage:common"))
    testImplementation(project(":lib:neoforge"))
    testImplementation(project(":lib:common"))
}

neoForge {
    // Storage's access transformer (FurnaceData's furnace fields), declared in Storage's neoforge.mods.toml.
    accessTransformers.from(file("src/main/resources/META-INF/accesstransformer.cfg"))
    runs.named("client") {
        // -PquickPlay=<world> opens runs/storage-neoforge/client/saves/<world> straight from the start.
        providers.gradleProperty("quickPlay").orNull?.let { programArguments.addAll("--quickPlaySingleplayer", it) }
    }
}

// Guide hot reload comes from maxtech.neoforge, since Storage has guide pages.

// The kubejs_* GameTests' scripts go into the GameTest server's game folder before a run with KubeJS; KubeJS reads
// startup scripts while it is constructed, so they must be there before the game starts. Without KubeJS the folder is
// left alone (nothing reads it).
val kubeJsGameTests = (providers.gradleProperty("withKubeJs").orElse(providers.gradleProperty("withKubeJS")))
    .map { it.trim().toBoolean() }.getOrElse(false)
if (kubeJsGameTests) {
    val scripts = file("src/gametest/kubejs")
    val target = rootProject.layout.projectDirectory.dir("runs/storage-neoforge/gameTestServer/kubejs").asFile
    tasks.matching { it.name == "runGameTestServer" }.configureEach {
        doFirst {
            for (folder in listOf("startup_scripts", "server_scripts")) {
                target.resolve(folder).deleteRecursively()
            }
            scripts.copyRecursively(target, overwrite = true)
        }
    }
}

// runSuiteClient: Storage and Farms in one dev client, to see them side by side on one Lib. Dev only; the other runs
// keep loading Storage alone.
maxtech.suiteClient(":farms")

// -PwriteSaveFixture=true adds save_fixture_write to the GameTest server, which builds a base and writes it over the
// save fixture in src/gametest/resources (docs/workflow.md, "Refreshing the save fixture"); only for a deliberate
// breaking save change.
if (providers.gradleProperty("writeSaveFixture").map { it.trim().toBoolean() }.getOrElse(false)) {
    neoForge.runs.named("gameTestServer") {
        systemProperty("maxtech_storage.saveFixtureOut",
            file("src/gametest/resources/fixtures/save_2026_12_04").absolutePath)
    }
}

// scripts/soak.sh and scripts/modpack-smoke.sh: -Psoak=<minutes> makes the dev server (runServer or runSuiteServer)
// build a base and time its ticks (SoakBase in the GameTest sources, which every dev run loads); -Psoak.<name>=<value>
// passes its other settings (profile, networks, kinds, jobs, rules, holograms, warmup, report, and the stress
// profile's ports, crafters, cpus, machines, viewers, drives). Never CI.
providers.gradleProperty("soak").orNull?.let { minutes ->
    neoForge.runs.matching { it.name == "server" || it.name == "suiteServer" }.configureEach {
        systemProperty("maxtech_storage.soak.minutes", minutes)
        for (name in listOf("profile", "networks", "kinds", "jobs", "rules", "holograms", "warmup", "report", "ports",
                "crafters", "cpus", "machines", "viewers", "drives")) {
            providers.gradleProperty("soak.$name").orNull?.let { systemProperty("maxtech_storage.soak.$name", it) }
        }
    }
}

// ---- Guide website ------------------------------------------------------------------------------------------------
// The in-game guide as a static website, built by .github/workflows/guide-site.yml (manual runs and v* tags). Steps:
//   ./gradlew :storage:neoforge:runExportGuide        a client starts, exports the guide, the game quits
//   ./gradlew :storage:neoforge:createGuideWebsite    turns the export into a site in build/guideWebsite/guide/<folder>
//   ./gradlew :storage:neoforge:serveGuideWebsite     serves build/guideWebsite on http://localhost:8000 until stopped
// GuideME 21.1.22 can export a guide but starts no export and has no site generator. The export is started by
// GuideSiteExport (storage.neoforge.guide), which also rewrites MaxTech's own tags (GuideWebExport). The site comes
// from the generator in GuideME 26.1.17-beta (guideme.internal.web.StaticSiteGenerator), plain Java that reads older
// exports, on Java 25; it needs no game but one Minecraft interface (StringRepresentable), which 1.21.1 has too. It has
// no title or logo arguments, so the site uses our copy of its page template (guide-web/templates/layout.html).
// Only the four values below are this guide's; another mod's guide repeats this section with its own.
val guideSiteId = "maxtech_storage:guide"
val guideSiteTitle = "MaxTech Storage"
val guideSiteFolder = "storage" // the site's path: guide/<folder>/
val guideSiteLogo = rootProject.file("docs/branding/maxtech_storage_icon_256.png")

val guideExportDir = layout.buildDirectory.dir("exportedGuide")
val guideWebsiteRoot = layout.buildDirectory.dir("guideWebsite")
// GuideME writes icons and scene pictures as WebP through FFmpeg (bytedeco), which it does not ship. MDG has no per-run
// classpath, so FFmpeg (this machine's natives only) joins the runtime classpath only when the export runs; never the
// jar or other runs. 6.0-1.5.9 is the version GuideME 21.1.22 and AE2 for 1.21.1 build against.
if (gradle.startParameter.taskNames.any { it.contains("ExportGuide") }) {
    val osName = System.getProperty("os.name").lowercase()
    val arch = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "arm64" else "x86_64"
    val platform = when {
        osName.contains("win") -> "windows-$arch"
        osName.contains("mac") -> "macosx-$arch"
        else -> "linux-$arch"
    }
    dependencies {
        runtimeOnly("org.bytedeco:ffmpeg:6.0-1.5.9")
        runtimeOnly("org.bytedeco:ffmpeg:6.0-1.5.9:$platform")
        runtimeOnly("org.bytedeco:javacpp:1.5.9:$platform")
    }
}
neoForge {
    runs.register("exportGuide") {
        client()
        systemProperty("maxtech.guideExport", guideSiteId)
        systemProperty("maxtech.guideExportDir", guideExportDir.get().asFile.absolutePath)
    }
}
tasks.matching { it.name == "runExportGuide" }.configureEach {
    group = "guide"
    outputs.dir(guideExportDir)
    // The export is the game's output: always run it, never restore it from a cache.
    outputs.upToDateWhen { false }
    val dir = guideExportDir.get().asFile
    doFirst { dir.deleteRecursively() }
}
// The generator's --web-assets: our page template with the guide's title, plus the logo (also the favicon).
val guideWebAssets = tasks.register<Sync>("guideWebAssets") {
    into(layout.buildDirectory.dir("guideWebAssets"))
    val title = guideSiteTitle
    inputs.property("title", title)
    from("guide-web/templates") {
        into("templates")
        filter { line: String -> line.replace("{{MAXTECH_GUIDE_TITLE}}", title) }
    }
    from(guideSiteLogo) {
        into("assets")
        rename { "guide_logo.png" }
    }
}
// The generator's own jar, without its dependencies: the rest comes from this mod's runtime classpath minus GuideME
// 21.1.22, whose classes share packages with it, plus stubs of the 26.1 Minecraft classes it needs to load
// (guide-web/generator-stubs; the generator's classpath only).
val guideSiteGenerator = configurations.detachedConfiguration(
    dependencies.create("org.appliedenergistics:guideme:26.1.17-beta"),
).apply { isTransitive = false }
val guideSiteGeneratorStubs = tasks.register<JavaCompile>("compileGuideSiteGeneratorStubs") {
    source(fileTree("guide-web/generator-stubs"))
    classpath = files()
    destinationDirectory = layout.buildDirectory.dir("guideSiteGeneratorStubs")
    options.release = 21
}
val createGuideWebsite = tasks.register<JavaExec>("createGuideWebsite") {
    group = "guide"
    description = "Builds the static guide website from the last runExportGuide."
    dependsOn(guideWebAssets)
    inputs.dir(guideExportDir)
    inputs.files(guideWebAssets)
    outputs.dir(guideWebsiteRoot)
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    classpath = files(guideSiteGenerator, guideSiteGeneratorStubs) + sourceSets.main.get().runtimeClasspath
        .filter { !it.name.startsWith("guideme-") }
    // A package-private class with a public main, which the launcher accepts.
    mainClass = "guideme.internal.web.StaticSiteGenerator"
    val root = guideWebsiteRoot.get().asFile
    doFirst { root.deleteRecursively() } // the generator has no --clean
    // GuideME 21.1's export names a scene's textures from the site root ("/minecraft/textures/..."), and the 3D viewer
    // puts the page's prefix to the root ("" or "../") in front. Under a sub-path such as /maxtech/guide/storage/ that
    // leaves the root, so the prefix loses its trailing slash ("." or ".."), which makes the textures relative again.
    // The generator also misplaces a quote in external links (<a href="https://x title=""">); that is put right too.
    doLast {
        val prefix = Regex("data-scene-asset-prefix=\"([^\"]*)\"")
        val external = Regex("<a href=\"([^\" ]+) title=\"([^\"]*)\"\">")
        root.walk().filter { it.isFile && it.name.endsWith(".html") }.forEach { file ->
            val text = file.readText()
            val fixed = external.replace(prefix.replace(text) {
                "data-scene-asset-prefix=\"" + it.groupValues[1].removeSuffix("/").ifEmpty { "." } + "\""
            }) { "<a href=\"" + it.groupValues[1] + "\" title=\"" + it.groupValues[2] + "\">" }
            if (fixed != text) {
                file.writeText(fixed)
            }
        }
    }
    args(
        "--data", guideExportDir.get().asFile.absolutePath,
        "--output", root.resolve("guide/$guideSiteFolder").absolutePath,
        "--web-assets", layout.buildDirectory.dir("guideWebAssets").get().asFile.absolutePath,
    )
}
// The generator has no preview server; the JDK's jwebserver serves the folder instead.
tasks.register<Exec>("serveGuideWebsite") {
    group = "guide"
    description = "Serves the guide website on http://localhost:8000/guide/$guideSiteFolder/ until stopped."
    mustRunAfter(createGuideWebsite)
    val javaHome = javaToolchains.launcherFor(java.toolchain).map { it.metadata.installationPath }
    val windows = System.getProperty("os.name").lowercase().contains("win")
    executable = javaHome.get().file(if (windows) "bin/jwebserver.exe" else "bin/jwebserver").asFile.absolutePath
    args("-d", guideWebsiteRoot.get().asFile.absolutePath, "-p", "8000")
}
// ---- end guide website --------------------------------------------------------------------------------------------
