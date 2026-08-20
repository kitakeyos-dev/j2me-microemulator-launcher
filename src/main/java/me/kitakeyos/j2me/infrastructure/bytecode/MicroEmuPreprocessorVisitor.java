package me.kitakeyos.j2me.infrastructure.bytecode;

import me.kitakeyos.j2me.infrastructure.hook.HookDispatcher;
import org.objectweb.asm.ClassAdapter;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodAdapter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.logging.Logger;

/**
 * Patches MicroEmulator classes:
 * 1. org/microemu/app/classloader/ClassPreprocessor:
 *    Chains our HookClassVisitor into MIDlet bytecode instrumentation.
 * 2. org/microemu/app/classloader/MIDletClassLoader:
 *    Ensures classLoadByParent returns true for me.kitakeyos.* and org.objectweb.asm.*
 *    so HookDispatcher and runtime hook classes are loaded from parent classloader.
 */
public class MicroEmuPreprocessorVisitor extends ClassAdapter {

    private static final Logger logger = Logger.getLogger(MicroEmuPreprocessorVisitor.class.getName());
    private static final String PREPROCESSOR_CLASS = "org/microemu/app/classloader/ClassPreprocessor";
    private static final String MIDLET_LOADER_CLASS = "org/microemu/app/classloader/MIDletClassLoader";
    private static final String HELPER_CLASS = ByteCodeHelper.toInternalName(MidletHookHelper.class);

    private final ModificationTracker tracker;
    private boolean isPreprocessor = false;
    private boolean isMidletLoader = false;

    public MicroEmuPreprocessorVisitor(ClassVisitor cv, ModificationTracker tracker) {
        super(cv);
        this.tracker = tracker;
    }

    @Override
    public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
        this.isPreprocessor = PREPROCESSOR_CLASS.equals(name);
        this.isMidletLoader = MIDLET_LOADER_CLASS.equals(name);
        super.visit(version, access, name, signature, superName, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);

        if (isPreprocessor && "instrument".equals(name)) {
            logger.info("Patching MicroEmulator ClassPreprocessor.instrument to support MIDlet hooks");
            tracker.setModified(true);

            return new MethodAdapter(mv) {
                @Override
                public void visitMethodInsn(int opcode, String owner, String mName, String mDesc) {
                    super.visitMethodInsn(opcode, owner, mName, mDesc);
                    if (opcode == Opcodes.INVOKESPECIAL && owner.contains("ChangeCallsClassVisitor") && "<init>".equals(mName)) {
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, HELPER_CLASS, "wrap",
                                "(Lorg/objectweb/asm/ClassVisitor;)Lorg/objectweb/asm/ClassVisitor;");
                    }
                }
            };
        }

        if (isMidletLoader && "classLoadByParent".equals(name) && "(Ljava/lang/String;)Z".equals(desc)) {
            logger.info("Patching MicroEmulator MIDletClassLoader.classLoadByParent to delegate me.kitakeyos.*");
            tracker.setModified(true);

            return new MethodAdapter(mv) {
                @Override
                public void visitCode() {
                    super.visitCode();
                    Label next = new Label();

                    // if (name == null) goto next;
                    mv.visitVarInsn(Opcodes.ALOAD, 1);
                    mv.visitJumpInsn(Opcodes.IFNULL, next);

                    // if (name.startsWith("me.kitakeyos.")) return true;
                    mv.visitVarInsn(Opcodes.ALOAD, 1);
                    mv.visitLdcInsn("me.kitakeyos.");
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z");
                    Label checkAsm = new Label();
                    mv.visitJumpInsn(Opcodes.IFEQ, checkAsm);
                    mv.visitInsn(Opcodes.ICONST_1);
                    mv.visitInsn(Opcodes.IRETURN);

                    // if (name.startsWith("org.objectweb.asm.")) return true;
                    mv.visitLabel(checkAsm);
                    mv.visitVarInsn(Opcodes.ALOAD, 1);
                    mv.visitLdcInsn("org.objectweb.asm.");
                    mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/String", "startsWith", "(Ljava/lang/String;)Z");
                    mv.visitJumpInsn(Opcodes.IFEQ, next);
                    mv.visitInsn(Opcodes.ICONST_1);
                    mv.visitInsn(Opcodes.IRETURN);

                    mv.visitLabel(next);
                }
            };
        }

        if (isMidletLoader && "<init>".equals(name)) {
            tracker.setModified(true);
            return new MethodAdapter(mv) {
                @Override
                public void visitInsn(int opcode) {
                    if (opcode == Opcodes.RETURN) {
                        mv.visitVarInsn(Opcodes.ALOAD, 0);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC,
                                ByteCodeHelper.toInternalName(HookDispatcher.class),
                                "registerMidletClassLoader", "(Ljava/lang/ClassLoader;)V");
                    }
                    super.visitInsn(opcode);
                }
            };
        }

        return mv;
    }
}
