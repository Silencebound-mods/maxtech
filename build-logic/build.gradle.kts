plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.moddev.gradle)
    implementation(libs.errorprone.gradle)
    implementation(libs.spotless.gradle)
    implementation(libs.asm)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
}

// The main build only builds this plugin's jar, so its tests follow the jar there: a broken check fails every build.
// (A finaliser, as the test classes compile against the jar.)
tasks.jar {
    finalizedBy(tasks.test)
}
