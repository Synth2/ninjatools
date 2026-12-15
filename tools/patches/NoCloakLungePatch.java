import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * No tailed beast cloak lunge (user 2026-11-20: "with every m1 my character lunges" -> "turn it off in every cloak"):
 * in ItemBijuCloak.applyEffects the lunge starts on `entity.swingTime == 1` (looking at a living thing within 15:
 * velocity = half the distance, then SC calls player.attack itself while within 5). Each read of LivingEntity.f_20913_
 * (swingTime) in that method is replaced by 0, so the lunge never starts (no pull, no auto-hit). Buffs, heal, smoke stay.
 * Usage: java NoCloakLungePatch <ItemBijuCloak.class in> <out>
 */
public class NoCloakLungePatch {
    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, ClassReader.EXPAND_FRAMES);
        int done = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("applyEffects")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETFIELD && f.name.equals("f_20913_")) {
                    InsnList r = new InsnList();
                    r.add(new InsnNode(Opcodes.POP));      // the entity
                    r.add(new InsnNode(Opcodes.ICONST_0)); // swingTime = 0
                    m.instructions.insert(n, r);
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
