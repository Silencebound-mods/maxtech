package dev.silencebound.maxtech.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.SourceSetContainer

/** The allowlist of [CheckInternalApiUse], shared by every mod. */
const val INTERNAL_API_ALLOWLIST = "config/internal-api-allowlist.txt"

/**
 * Registers `checkInternalApiUse` on a mod project other than Lib and makes `check` run it: every source set's classes
 * against Lib's common and NeoForge api jars (plan decision 6).
 */
fun Project.registerInternalApiCheck() {
    if (modGroupName == "lib") return
    val scope = configurations.dependencyScope("libApiForInternalCheck")
    val classpath = configurations.resolvable("libApiForInternalCheckClasspath") { extendsFrom(scope.get()) }
    dependencies.add(scope.name, dependencies.project(mapOf("path" to ":lib:common", "configuration" to "modApi")))
    dependencies.add(scope.name, dependencies.project(mapOf("path" to ":lib:neoforge", "configuration" to "modApi")))
    val projectPath = path
    val sourceSets = extensions.getByType(SourceSetContainer::class.java)
    val task = tasks.register("checkInternalApiUse", CheckInternalApiUse::class.java) {
        apiClasses.from(classpath)
        classes.from(provider { sourceSets.map { it.output.classesDirs } })
        allowlist.set(rootProject.layout.projectDirectory.file(INTERNAL_API_ALLOWLIST))
        this.projectPath.set(projectPath)
        marker.set(layout.buildDirectory.file("checkInternalApiUse/ok"))
    }
    tasks.named("check") { dependsOn(task) }
}
