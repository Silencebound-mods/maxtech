plugins {
    id("maxtech.neoforge")
}

dependencies {
    // JEI joins the dev runs only with withJei=true, to look at the mixer's recipe page (Lib's JEI plugin draws it);
    // never GameTest or datagen, never the jar.
    val withJei = providers.gradleProperty("withJei").map { it.trim().toBoolean() }.getOrElse(false) &&
        gradle.startParameter.taskNames.none { it.contains("GameTest", ignoreCase = true) || it.contains("runData") }
    if (withJei) {
        runtimeOnly(libs.jei.neoforge)
    }
}
