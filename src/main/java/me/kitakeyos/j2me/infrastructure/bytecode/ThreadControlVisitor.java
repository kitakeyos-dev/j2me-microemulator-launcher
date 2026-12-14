package me.kitakeyos.j2me.infrastructure.bytecode;

import me.kitakeyos.j2me.infrastructure.thread.ThreadControl;
import org.objectweb.asm.ClassAdapter;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodAdapter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Redirects the blocking calls of MIDlet classes to {@link ThreadControl} so stopped instances' threads
 * can be killed. Every rewrite keeps the exact stack effect (an instance call on the monitor becomes a
 * static call taking it as first argument), so no max-stack recomputation is needed.
 * <p>
 * Covers {@code Thread.sleep(J)}, the install-time {@code SpeedHelper.sleep(J)} (whose speed handling
 * ThreadControl takes over), {@code Thread.yield()} and {@code Object.wait()/wait(J)}.
 */
public class ThreadControlVisitor extends ClassAdapter {

    private static final String CONTROL = ByteCodeHelper.toInternalName(ThreadControl.class);
    private static final String SPEED_HELPER = SpeedHelperGenerator.CLASS_NAME;

    public ThreadControlVisitor(ClassVisitor cv) {
        super(cv);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        return new MethodAdapter(super.visitMethod(access, name, desc, signature, exceptions)) {
            @Override
            public void visitMethodInsn(int opcode, String owner, String mName, String mDesc) {
                if (opcode == Opcodes.INVOKESTATIC && "sleep".equals(mName) && "(J)V".equals(mDesc)
                        && ("java/lang/Thread".equals(owner) || SPEED_HELPER.equals(owner))) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, CONTROL, "sleep", "(J)V");
                } else if (opcode == Opcodes.INVOKESTATIC && "java/lang/Thread".equals(owner)
                        && "yield".equals(mName) && "()V".equals(mDesc)) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, CONTROL, "yieldThread", "()V");
                } else if (opcode == Opcodes.INVOKEVIRTUAL && "wait".equals(mName)
                        && ("()V".equals(mDesc) || "(J)V".equals(mDesc))) {
                    // any owner: wait() is final on Object, so obj.wait() always means Object.wait
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, CONTROL, "waitOn",
                            "(Ljava/lang/Object;" + mDesc.substring(1));
                } else {
                    super.visitMethodInsn(opcode, owner, mName, mDesc);
                }
            }
        };
    }
}
