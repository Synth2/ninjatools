import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * No Rinne Sharingan for the Ten Tails jinchuriki unless transformed (ninjatools RinneganHook, user 2026-11-18): in
 * ItemRinnegan.helmetTick, `entity.equals(EntityTenTails.getBijuManager().getJinchurikiPlayer())` (INVOKEVIRTUAL
 * Player.equals right after getJinchurikiPlayer) becomes RinneganHook.tenTailsJinchuriki(Player, Object). The jar then
 * needs ninjatools 4.293.1+ next to it.
 * Usage: java RinneSharinganPatch <ItemRinnegan.class in> <out>
 */
public class RinneSharinganPatch {
    static final String HOOK = "net/homer/ninjatools/RinneganHook";

    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, 0);
        int found = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("helmetTick")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof MethodInsnNode mi && mi.owner.equals(HOOK)) throw new IllegalStateException("already patched");
                if (!(n instanceof MethodInsnNode mi) || mi.getOpcode() != Opcodes.INVOKEVIRTUAL || !mi.name.equals("equals")
                        || !mi.desc.equals("(Ljava/lang/Object;)Z")) continue;
                AbstractInsnNode prev = mi.getPrevious();
                if (!(prev instanceof MethodInsnNode pm) || !pm.name.equals("getJinchurikiPlayer")) continue;
                MethodInsnNode hook = new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "tenTailsJinchuriki",
                        "(Lnet/minecraft/world/entity/player/Player;Ljava/lang/Object;)Z", false);
                m.instructions.set(mi, hook);
                found++;
            }
        }
        if (found != 1) throw new IllegalStateException("expected 1 jinchuriki check, found " + found);
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched jinchuriki check " + found);
    }
}
