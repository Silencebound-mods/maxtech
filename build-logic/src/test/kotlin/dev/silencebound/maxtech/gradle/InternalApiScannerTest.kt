package dev.silencebound.maxtech.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes.ACC_ABSTRACT
import org.objectweb.asm.Opcodes.ACC_ANNOTATION
import org.objectweb.asm.Opcodes.ACC_INTERFACE
import org.objectweb.asm.Opcodes.ACC_PUBLIC
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.H_INVOKESTATIC
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Opcodes.V21
import org.objectweb.asm.Type

/** Builds tiny class files with ASM: an api with internal members, and users that do or do not reach them. */
class InternalApiScannerTest {
    private val internal = "Lorg/jetbrains/annotations/ApiStatus\$Internal;"

    private fun type(name: String, superName: String = "java/lang/Object", interfaces: List<String> = emptyList(),
                     access: Int = ACC_PUBLIC, internalType: Boolean = false,
                     body: ClassWriter.() -> Unit = {}): ByteArray {
        val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
        writer.visit(V21, access, name, null, superName, interfaces.toTypedArray())
        if (internalType) writer.visitAnnotation(internal, false).visitEnd()
        writer.body()
        writer.visitEnd()
        return writer.toByteArray()
    }

    private fun ClassWriter.staticMethod(name: String, internalMember: Boolean = false,
                                         code: (MethodVisitor) -> Unit = {}) {
        val method = visitMethod(ACC_PUBLIC or ACC_STATIC, name, "()V", null, null)
        if (internalMember) method.visitAnnotation(internal, false).visitEnd()
        method.visitCode()
        code(method)
        method.visitInsn(RETURN)
        method.visitMaxs(0, 0)
        method.visitEnd()
    }

    private fun ClassWriter.instanceMethod(name: String, internalMember: Boolean = false) {
        val method = visitMethod(ACC_PUBLIC, name, "()V", null, null)
        if (internalMember) method.visitAnnotation(internal, false).visitEnd()
        method.visitCode()
        method.visitInsn(RETURN)
        method.visitMaxs(0, 0)
        method.visitEnd()
    }

    private fun scanner(): InternalApiScanner {
        val scanner = InternalApiScanner()
        scanner.addApi(type("api/Hub") {
            staticMethod("install", internalMember = true)
            staticMethod("use")
        })
        scanner.addApi(type("api/Hub\$Factory", access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT,
            internalType = true))
        scanner.addApi(type("api/Base") { instanceMethod("reset", internalMember = true) })
        scanner.addApi(type("api/Child", superName = "api/Base"))
        return scanner
    }

    @Test
    fun publicCallsPass() {
        val scanner = scanner()
        scanner.addUser(type("mod/Clean") {
            staticMethod("run") { it.visitMethodInsn(INVOKESTATIC, "api/Hub", "use", "()V", false) }
        })
        assertEquals(emptyList<InternalApiScanner.Use>(), scanner.uses())
    }

    @Test
    fun internalMemberCallsAreFound() {
        val scanner = scanner()
        scanner.addUser(type("mod/Caller") {
            staticMethod("run") {
                it.visitMethodInsn(INVOKESTATIC, "api/Hub", "use", "()V", false)
                it.visitMethodInsn(INVOKESTATIC, "api/Hub", "install", "()V", false)
            }
        })
        assertEquals(listOf(InternalApiScanner.Use("mod.Caller", "api.Hub#install")), scanner.uses())
    }

    @Test
    fun inheritedInternalMembersAreFoundThroughSubtypes() {
        val scanner = scanner()
        scanner.addUser(type("mod/Mine", superName = "api/Child"))
        scanner.addUser(type("mod/Caller") {
            staticMethod("run") { it.visitMethodInsn(INVOKEVIRTUAL, "mod/Mine", "reset", "()V", false) }
        })
        assertEquals(listOf(InternalApiScanner.Use("mod.Caller", "api.Base#reset")), scanner.uses())
    }

    @Test
    fun internalTypesAreFoundWhenImplemented() {
        val scanner = scanner()
        scanner.addUser(type("mod/Impl", interfaces = listOf("api/Hub\$Factory")))
        assertEquals(listOf(InternalApiScanner.Use("mod.Impl", "api.Hub\$Factory")), scanner.uses())
    }

    @Test
    fun methodReferencesAreFound() {
        val scanner = scanner()
        scanner.addUser(type("mod/Ref") {
            staticMethod("run") {
                val bootstrap = Handle(H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                    "(Ljava/lang/invoke/MethodHandles\$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;" +
                        "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)" +
                        "Ljava/lang/invoke/CallSite;", false)
                it.visitInvokeDynamicInsn("run", "()Ljava/lang/Runnable;", bootstrap, Type.getType("()V"),
                    Handle(H_INVOKESTATIC, "api/Hub", "install", "()V", false), Type.getType("()V"))
                it.visitInsn(POP)
            }
        })
        assertEquals(listOf(InternalApiScanner.Use("mod.Ref", "api.Hub#install")), scanner.uses())
    }

    private fun ClassWriter.method(name: String, descriptor: String, signature: String? = null,
                                   exceptions: Array<String>? = null, annotation: String? = null,
                                   parameterAnnotation: String? = null) {
        val method = visitMethod(ACC_PUBLIC, name, descriptor, signature, exceptions)
        if (annotation != null) method.visitAnnotation(annotation, false).visitEnd()
        if (parameterAnnotation != null) method.visitParameterAnnotation(0, parameterAnnotation, false).visitEnd()
        method.visitCode()
        method.visitInsn(RETURN)
        method.visitMaxs(0, 0)
        method.visitEnd()
    }

    private val factory = "api/Hub\$Factory"
    private val factoryType = "Lapi/Hub\$Factory;"

    private fun assertFactoryUse(user: String, bytes: ByteArray) {
        val scanner = scanner()
        scanner.addUser(bytes)
        assertEquals(listOf(InternalApiScanner.Use(user, "api.Hub\$Factory")), scanner.uses())
    }

    @Test
    fun fieldTypesAreFound() {
        assertFactoryUse("mod.F", type("mod/F") {
            visitField(ACC_PUBLIC, "f", factoryType, null, null).visitEnd()
        })
    }

    @Test
    fun parameterTypesAreFound() {
        assertFactoryUse("mod.P", type("mod/P") { method("m", "($factoryType)V") })
    }

    @Test
    fun returnTypesAreFound() {
        assertFactoryUse("mod.R", type("mod/R") { method("m", "()$factoryType") })
    }

    @Test
    fun arrayTypesAreFound() {
        assertFactoryUse("mod.A", type("mod/A") { method("m", "([$factoryType)V") })
    }

    @Test
    fun thrownTypesAreFound() {
        assertFactoryUse("mod.T", type("mod/T") { method("m", "()V", exceptions = arrayOf(factory)) })
    }

    @Test
    fun genericFieldArgumentsAreFound() {
        assertFactoryUse("mod.G", type("mod/G") {
            visitField(ACC_PUBLIC, "f", "Ljava/util/List;", "Ljava/util/List<$factoryType>;", null).visitEnd()
        })
    }

    @Test
    fun genericMethodBoundsAreFound() {
        assertFactoryUse("mod.B", type("mod/B") {
            method("m", "()V", signature = "<T::$factoryType>()V")
        })
    }

    @Test
    fun genericSuperclassArgumentsAreFound() {
        val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
        writer.visit(V21, ACC_PUBLIC, "mod/S", "Ljava/lang/Object;Ljava/lang/Comparable<$factoryType>;",
            "java/lang/Object", arrayOf("java/lang/Comparable"))
        writer.visitEnd()
        assertFactoryUse("mod.S", writer.toByteArray())
    }

    @Test
    fun classAnnotationsAreFound() {
        val scanner = scanner()
        scanner.addApi(type("api/Marker", access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT or ACC_ANNOTATION,
            internalType = true))
        scanner.addUser(type("mod/C") { visitAnnotation("Lapi/Marker;", false).visitEnd() })
        assertEquals(listOf(InternalApiScanner.Use("mod.C", "api.Marker")), scanner.uses())
    }

    @Test
    fun memberAnnotationsAreFound() {
        val scanner = scanner()
        scanner.addApi(type("api/Marker", access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT or ACC_ANNOTATION,
            internalType = true))
        scanner.addUser(type("mod/M") {
            method("a", "()V", annotation = "Lapi/Marker;")
            method("b", "(I)V", parameterAnnotation = "Lapi/Marker;")
            visitField(ACC_PUBLIC, "f", "I", null, null).apply { visitAnnotation("Lapi/Marker;", false).visitEnd() }
        })
        assertEquals(listOf(InternalApiScanner.Use("mod.M", "api.Marker")), scanner.uses())
    }

    @Test
    fun annotationClassValuesAreFound() {
        val scanner = scanner()
        scanner.addUser(type("mod/V") {
            visitAnnotation("Ljava/lang/Deprecated;", false).apply {
                visit("x", Type.getType(factoryType))
                visitEnd()
            }
        })
        assertEquals(listOf(InternalApiScanner.Use("mod.V", "api.Hub\$Factory")), scanner.uses())
    }

    @Test
    fun overridesOfInternalMethodsAreFound() {
        val scanner = scanner()
        scanner.addUser(type("mod/Over", superName = "api/Child") { method("reset", "()V") })
        assertEquals(listOf(InternalApiScanner.Use("mod.Over", "api.Base#reset")), scanner.uses())
    }

    @Test
    fun overridesOfPublicMethodsPass() {
        val scanner = scanner()
        scanner.addUser(type("mod/Fine", superName = "api/Child") { method("other", "()V") })
        assertEquals(emptyList<InternalApiScanner.Use>(), scanner.uses())
    }
}
