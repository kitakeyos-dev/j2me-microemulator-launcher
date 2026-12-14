package me.kitakeyos.j2me.infrastructure.bytecode;

import me.kitakeyos.j2me.infrastructure.media.MediaPlayerRegistry;
import org.objectweb.asm.ClassAdapter;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodAdapter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.Arrays;

/**
 * Makes every class that directly implements {@code javax.microedition.media.Player} (MicroEmulator's
 * MidiAudioPlayer, SampledAudioPlayer, BasicPlayer...) call {@link MediaPlayerRegistry#register} at the end
 * of its constructors, so instance shutdown can close them. Subclasses (e.g. PCTonePlayer extends
 * BasicPlayer) are covered through their superclass constructor.
 */
public class MediaPlayerTrackingVisitor extends ClassAdapter {

    private static final String PLAYER = "javax/microedition/media/Player";
    private static final String REGISTRY = ByteCodeHelper.toInternalName(MediaPlayerRegistry.class);

    private final ModificationTracker tracker;
    private boolean isPlayer;

    public MediaPlayerTrackingVisitor(ClassVisitor cv, ModificationTracker tracker) {
        super(cv);
        this.tracker = tracker;
    }

    @Override
    public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
        isPlayer = (access & Opcodes.ACC_INTERFACE) == 0
                && interfaces != null && Arrays.asList(interfaces).contains(PLAYER);
        super.visit(version, access, name, signature, superName, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        MethodVisitor mv = super.visitMethod(access, name, desc, signature, exceptions);
        if (!isPlayer || !"<init>".equals(name)) {
            return mv;
        }
        tracker.setModified(true);
        return new MethodAdapter(mv) {
            @Override
            public void visitInsn(int opcode) {
                if (opcode == Opcodes.RETURN) {
                    // Constructors already use stack >= 1 (ALOAD 0 for super()), so maxStack holds
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitMethodInsn(Opcodes.INVOKESTATIC, REGISTRY, "register", "(Ljava/lang/Object;)V");
                }
                super.visitInsn(opcode);
            }
        };
    }
}
