package dev.silencebound.maxtech.gradle

import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type

/**
 * Finds uses of `@ApiStatus.Internal` api members in compiled classes (plan decision 6: install points stay internal
 * api members, and the mods must not call them). Feed it the api's classes with [addApi] and the mod's with [addUser],
 * then call [uses].
 *
 * An api type is internal when it or an enclosing type carries the annotation; a member is internal when it does or
 * its type is. A use is a call, field access, method reference, `new`, cast, `instanceof`, class literal, or a class
 * that extends or implements an internal type. Calls resolve through the class hierarchy of both class sets, so an
 * internal method reached through a subclass or an interface still counts. Bytecode, not source: the annotation has
 * class retention, so the check sees exactly what javac resolved.
 */
class InternalApiScanner {
    /** One use: [user] (a class, dotted) reaches [target], `pkg.Type` or `pkg.Type#member`. */
    data class Use(val user: String, val target: String)

    private class Info(val name: String, val superName: String?, val interfaces: List<String>) {
        var internalType = false
        val members = HashSet<String>()
        val internalMembers = HashSet<String>()
    }

    private val api = HashMap<String, Info>()
    private val users = HashMap<String, Info>()
    private val userBytes = ArrayList<ByteArray>()

    /** Adds one api class file. */
    fun addApi(bytes: ByteArray) {
        val info = read(bytes, members = true)
        api[info.name] = info
    }

    /** Adds one class file of the mod being checked. */
    fun addUser(bytes: ByteArray) {
        val info = read(bytes, members = false)
        users[info.name] = info
        userBytes.add(bytes)
    }

    /** Every distinct use of an internal api type or member by the mod's classes, sorted. */
    fun uses(): List<Use> {
        val found = LinkedHashSet<Use>()
        for (bytes in userBytes) {
            ClassReader(bytes).accept(UseCollector(found), ClassReader.SKIP_FRAMES)
        }
        return found.sortedWith(compareBy({ it.target }, { it.user }))
    }

    private fun read(bytes: ByteArray, members: Boolean): Info {
        var info: Info? = null
        ClassReader(bytes).accept(object : ClassVisitor(Opcodes.ASM9) {
            override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?,
                               interfaces: Array<out String>?) {
                info = Info(name, superName, interfaces?.toList() ?: emptyList())
            }

            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                if (descriptor == INTERNAL) info!!.internalType = true
                return null
            }

            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?,
                                     exceptions: Array<out String>?): MethodVisitor? {
                if (!members) return null
                val key = name + descriptor
                info!!.members.add(key)
                return object : MethodVisitor(Opcodes.ASM9) {
                    override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                        if (descriptor == INTERNAL) info!!.internalMembers.add(key)
                        return null
                    }
                }
            }

            override fun visitField(access: Int, name: String, descriptor: String, signature: String?,
                                    value: Any?): FieldVisitor? {
                if (!members) return null
                val key = "$name:$descriptor"
                info!!.members.add(key)
                return object : FieldVisitor(Opcodes.ASM9) {
                    override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                        if (descriptor == INTERNAL) info!!.internalMembers.add(key)
                        return null
                    }
                }
            }
        }, ClassReader.SKIP_CODE or ClassReader.SKIP_FRAMES)
        return info!!
    }

    /** Whether the api type [name] (internal name) or a type enclosing it is internal. */
    private fun internalType(name: String): Boolean {
        var current = name
        while (true) {
            if (api[current]?.internalType == true) return true
            val nested = current.lastIndexOf('$')
            if (nested < 0) return false
            current = current.substring(0, nested)
        }
    }

    /** The api class declaring [key] as seen from [owner], walking supertypes of both class sets; null if none. */
    private fun declaring(owner: String, key: String, seen: MutableSet<String> = HashSet()): Info? {
        if (!seen.add(owner)) return null
        val apiInfo = api[owner]
        if (apiInfo != null && key in apiInfo.members) return apiInfo
        val info = apiInfo ?: users[owner] ?: return null
        for (parent in listOfNotNull(info.superName) + info.interfaces) {
            declaring(parent, key, seen)?.let { return it }
        }
        return null
    }

    private inner class UseCollector(private val found: MutableSet<Use>) : ClassVisitor(Opcodes.ASM9) {
        private lateinit var user: String

        override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?,
                           interfaces: Array<out String>?) {
            user = name
            superName?.let { type(it) }
            interfaces?.forEach { type(it) }
        }

        fun type(internalName: String) {
            val name = Type.getObjectType(internalName).let {
                if (it.sort == Type.ARRAY) it.elementType.internalName else it.internalName
            }
            if (internalType(name)) found.add(Use(dotted(user), dotted(name)))
        }

        fun member(owner: String, name: String, key: String) {
            if (owner.startsWith("[")) return
            val declaring = declaring(owner, key) ?: return
            if (internalType(declaring.name)) {
                found.add(Use(dotted(user), dotted(declaring.name)))
            } else if (key in declaring.internalMembers) {
                found.add(Use(dotted(user), dotted(declaring.name) + "#" + name))
            }
        }

        fun constant(value: Any?) {
            when (value) {
                is Type -> when (value.sort) {
                    Type.OBJECT -> type(value.internalName)
                    Type.ARRAY -> constant(value.elementType)
                }
                is Handle -> handle(value)
            }
        }

        fun handle(handle: Handle) {
            if (handle.tag <= Opcodes.H_PUTSTATIC) member(handle.owner, handle.name, "${handle.name}:${handle.desc}")
            else member(handle.owner, handle.name, handle.name + handle.desc)
        }

        override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?,
                                 exceptions: Array<out String>?): MethodVisitor = object : MethodVisitor(Opcodes.ASM9) {
            override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String,
                                         isInterface: Boolean) {
                member(owner, name, name + descriptor)
            }

            override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
                member(owner, name, "$name:$descriptor")
            }

            override fun visitTypeInsn(opcode: Int, type: String) {
                type(type)
            }

            override fun visitLdcInsn(value: Any?) {
                constant(value)
            }

            override fun visitInvokeDynamicInsn(name: String, descriptor: String, bootstrapMethodHandle: Handle,
                                                vararg bootstrapMethodArguments: Any?) {
                bootstrapMethodArguments.forEach { constant(it) }
            }
        }
    }

    private companion object {
        const val INTERNAL = "Lorg/jetbrains/annotations/ApiStatus\$Internal;"

        fun dotted(internalName: String) = internalName.replace('/', '.')
    }
}
