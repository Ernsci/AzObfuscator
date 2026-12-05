package studio.azstudio.azobfuscator.core;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

import static org.objectweb.asm.Opcodes.*;

final class RuntimeClassFixture {
    private RuntimeClassFixture() {}

    static byte[] bytes() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V21, ACC_PUBLIC, "demo/Calc", null, "java/lang/Object", null);

        MethodVisitor init = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        MethodVisitor sum = cw.visitMethod(ACC_PUBLIC, "sum", "()I", null, null);
        sum.visitCode();
        sum.visitLdcInsn(40);
        sum.visitInsn(ICONST_2);
        sum.visitInsn(IADD);
        sum.visitInsn(IRETURN);
        sum.visitMaxs(2, 1);
        sum.visitEnd();

        MethodVisitor label = cw.visitMethod(ACC_PUBLIC, "label", "(I)Ljava/lang/String;", null, null);
        label.visitCode();
        label.visitTypeInsn(NEW, "java/lang/StringBuilder");
        label.visitInsn(DUP);
        label.visitMethodInsn(INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false);
        label.visitLdcInsn("ok-");
        label.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
        label.visitVarInsn(ILOAD, 1);
        label.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(I)Ljava/lang/StringBuilder;", false);
        label.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false);
        label.visitInsn(ARETURN);
        label.visitMaxs(2, 2);
        label.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }
}
