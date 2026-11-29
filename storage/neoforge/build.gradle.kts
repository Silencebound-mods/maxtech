plugins {
    id("maxtech.neoforge")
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
    // KubeJS and FTB Teams are compiled against only, as Lib's optional compat; Storage's other compat packages (AE2,
    // RS, Curios, KubeJS, FTB Teams, CC: Tweaked) are not on 1.21.1 yet, so those mods do not join its dev runs.
    compileOnly(libs.kubejs)
    compileOnly(libs.rhino)
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    // JEI and Jade join the dev runs; never the jar.
    // With withRei=true, REI (plus the Architectury and Cloth Config it requires) replaces JEI in the dev runs, since two
    // viewers would draw their overlays over each other. Never GameTest or datagen, never the jar.
    val withRei = providers.gradleProperty("withRei").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withRei) {
        runtimeOnly(libs.rei.neoforge)
        runtimeOnly(libs.architectury.neoforge)
        runtimeOnly(libs.cloth.config.neoforge)
    } else {
        runtimeOnly(libs.jei.neoforge)
    }
    runtimeOnly(libs.jade.neoforge)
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

// runSuiteClient: Storage and Farms in one dev client, to see them side by side on one Lib. Dev only; the other runs
// keep loading Storage alone.
maxtech.suiteClient(":farms")
