package dev.silencebound.maxtech.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.zip.ZipFile

/**
 * Fails the build when a mod's classes use an `@ApiStatus.Internal` type or member of Lib's api ([InternalApiScanner]),
 * unless the use is on the [allowlist] with a reason. Allowlist lines are `<project> <target> -- <reason>`, where the
 * project is a Gradle path (`:storage:neoforge`) and the target is what the failure names (`pkg.Type` or
 * `pkg.Type#member`); `#` starts a comment line. An entry for this project that nothing uses any more fails too, so the
 * list never outgrows the code.
 */
abstract class CheckInternalApiUse : DefaultTask() {
    /** Lib's api: class directories or jars. */
    @get:Classpath
    abstract val apiClasses: ConfigurableFileCollection

    /** The mod's compiled classes: class directories. */
    @get:Classpath
    abstract val classes: ConfigurableFileCollection

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val allowlist: RegularFileProperty

    /** The checked project's Gradle path, the first word of its allowlist lines. */
    @get:Input
    abstract val projectPath: Property<String>

    @get:OutputFile
    abstract val marker: RegularFileProperty

    init {
        group = "verification"
        description = "Fails on uses of @ApiStatus.Internal members of Lib's api."
    }

    @TaskAction
    fun check() {
        val scanner = InternalApiScanner()
        apiClasses.files.forEach { classFiles(it) { bytes -> scanner.addApi(bytes) } }
        classes.files.forEach { classFiles(it) { bytes -> scanner.addUser(bytes) } }
        val allowed = readAllowlist()
        val uses = scanner.uses()
        val refused = uses.filter { it.target !in allowed }
        val stale = allowed.keys - uses.map { it.target }.toSet()
        val problems = ArrayList<String>()
        for ((target, users) in refused.groupBy { it.target }) {
            val shown = users.take(3).joinToString { it.user.substringAfterLast('.') }
            val more = if (users.size > 3) " and ${users.size - 3} more" else ""
            problems.add("$target is @ApiStatus.Internal; used by $shown$more")
        }
        stale.sorted().forEach { problems.add("allowlist entry '${projectPath.get()} $it' matches no use any more") }
        if (problems.isNotEmpty()) {
            val where = allowlist.orNull?.asFile?.path ?: "the allowlist"
            throw GradleException(problems.joinToString("\n", postfix = "\nUse the public api instead, or add " +
                "'<project> <target> -- <reason>' to $where (docs/api/lib-1.0.md, Checks)."))
        }
        logger.info("$path: ${uses.size} allowlisted use(s) of internal api members")
        marker.get().asFile.apply { parentFile.mkdirs(); writeText("${uses.size}\n") }
    }

    private fun readAllowlist(): Map<String, String> {
        val file = allowlist.orNull?.asFile ?: return emptyMap()
        if (!file.isFile) return emptyMap()
        val entries = LinkedHashMap<String, String>()
        file.readLines().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val parts = line.split(" -- ", limit = 2)
            val words = parts[0].trim().split(Regex("\\s+"))
            val reason = parts.getOrNull(1)?.trim().orEmpty()
            if (words.size != 2 || reason.isEmpty()) {
                throw GradleException("${file.path}:${index + 1}: expected '<project> <target> -- <reason>'")
            }
            if (words[0] == projectPath.get()) entries[words[1]] = reason
        }
        return entries
    }

    private fun classFiles(root: File, action: (ByteArray) -> Unit) {
        when {
            root.isDirectory -> root.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }
                .forEach { action(it.readBytes()) }
            root.isFile && root.name.endsWith(".jar") -> ZipFile(root).use { zip ->
                zip.entries().asSequence().filter { it.name.endsWith(".class") }
                    .forEach { action(zip.getInputStream(it).readBytes()) }
            }
        }
    }
}
