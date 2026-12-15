import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * Chidori rework (ChidoriLook draws it now): in EntityChidori$EC.m_8119_ (tick) both
 * EntityLightningArc.spawnAsParticle(Level, 7 doubles, int[]) calls are replaced by pops of their arguments, so
 * ShinobiCraft's arc particles round the Chidori are gone (its smoke stays).
 * Usage: java NoChidoriArcsPatch <EntityChidori$EC.class in> <out>
 */
public class NoChidoriArcsPatch {
    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, ClassReader.EXPAND_FRAMES);
        int done = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("m_8119_")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof MethodInsnNode mi && mi.name.equals("spawnAsParticle") && mi.owner.equals("net/narutomod/entity/EntityLightningArc")
                        && mi.desc.equals("(Lnet/minecraft/world/level/Level;DDDDDDD[I)V")) {
                    InsnList pops = new InsnList();
                    pops.add(new InsnNode(Opcodes.POP));
                    for (int i = 0; i < 7; i++) pops.add(new InsnNode(Opcodes.POP2));
                    pops.add(new InsnNode(Opcodes.POP));
                    m.instructions.insert(n, pops);
                    m.instructions.remove(n);
                    done++;
                }
            }
        }
        if (done == 0) {
            System.out.println("nothing to patch (already patched?)");
            Files.write(Path.of(a[1]), Files.readAllBytes(Path.of(a[0])));
            return;
        }
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched " + done);
    }
}
