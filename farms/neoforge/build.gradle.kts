plugins {
    id("maxtech.neoforge")
}

dependencies {
    // Jade joins the dev runs as in Lib's; never the jar.
    runtimeOnly(libs.jade.neoforge)
}
