import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * Kamui warp rework (ninjatools KamuiAim): in ItemMangekyoSharinganObito.kamuiJikukanIdo the aim ray
 * ProcedureUtils.objectEntityLookingAt(Entity, double, boolean) goes through KamuiAim.aim (lock-on, slack, reliable
 * self-warp) and the hold's Particles.spawnParticle(PORTAL_SPIRAL...) goes through KamuiAim.swirl (the Kamui Raikiri
 * vortex). Same descriptors, only owner and name change. The jar then needs ninjatools 4.292.0+ next to it.
 * Usage: java KamuiAimPatch <ItemMangekyoSharinganObito.class in> <out>
 */
public class KamuiAimPatch {
    static final String HOOK = "net/homer/ninjatools/KamuiAim";

    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, 0);
        int aim = 0, swirl = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("kamuiJikukanIdo")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (!(n instanceof MethodInsnNode mi) || mi.getOpcode() != Opcodes.INVOKESTATIC) continue;
                if (mi.owner.equals(HOOK)) throw new IllegalStateException("already patched");
                if (mi.owner.equals("net/narutomod/procedure/ProcedureUtils") && mi.name.equals("objectEntityLookingAt")
                        && mi.desc.equals("(Lnet/minecraft/world/entity/Entity;DZ)Lnet/minecraft/world/phys/HitResult;")) {
                    mi.owner = HOOK;
                    mi.name = "aim";
                    aim++;
                } else if (mi.owner.equals("net/narutomod/particle/Particles") && mi.name.equals("spawnParticle")
                        && mi.desc.equals("(Lnet/minecraft/world/level/Level;Lnet/narutomod/particle/Particles$Types;DDDIDDDDDD[I)V")) {
                    mi.owner = HOOK;
                    mi.name = "swirl";
                    swirl++;
                }
            }
        }
        if (aim != 1 || swirl != 1) throw new IllegalStateException("expected 1 aim + 1 particle call, found " + aim + " + " + swirl);
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched aim " + aim + ", swirl " + swirl);
    }
}
