import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * The Rasengan hit's giant whirlpool disc (user: "that weird thing that goes vertical"): in EntityRasengan$EC.m_7334_
 * (push(Entity)) the Particles$Renderer.spawnParticles(WHIRLPOOL, ...) call is replaced by pops of its arguments, so
 * nothing is spawned; damage, push and sound stay. Other jutsu keep their whirlpools.
 * Usage: java NoWhirlpoolPatch <EntityRasengan$EC.class in> <out>
 */
public class NoWhirlpoolPatch {
    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, ClassReader.EXPAND_FRAMES);
        int done = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("m_7334_")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof MethodInsnNode mi && mi.name.equals("spawnParticles") && mi.owner.equals("net/narutomod/particle/Particles$Renderer")
                        && mi.desc.equals("(Lnet/narutomod/particle/Particles$Types;DDDIDDDDDD[I)V")) {
                    InsnList pops = new InsnList();
                    pops.add(new InsnNode(Opcodes.POP));           // int[]
                    for (int i = 0; i < 6; i++) pops.add(new InsnNode(Opcodes.POP2)); // 6 doubles
                    pops.add(new InsnNode(Opcodes.POP));           // int count
                    for (int i = 0; i < 3; i++) pops.add(new InsnNode(Opcodes.POP2)); // x y z
                    pops.add(new InsnNode(Opcodes.POP));           // Types
                    pops.add(new InsnNode(Opcodes.POP));           // the Renderer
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
