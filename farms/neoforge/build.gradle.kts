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
}
