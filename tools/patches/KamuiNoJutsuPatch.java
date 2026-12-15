import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * Kamui nerf: while phased (persistent data "kamui_intangible") your body is in the other dimension, so jutsu scrolls
 * don't fire. In ItemJutsu.dispatchJutsuKey both JutsuKeyHandler.apply calls (main hand, off hand) go through a new
 * static ItemJutsu.nt$kamuiApply, which says "not handled" for a key press while phased; the dojutsu keys still work
 * (so Kamui can be turned off) and key releases pass through (a charging jutsu still ends).
 * Usage: java KamuiNoJutsuPatch <ItemJutsu.class in> <out>
 */
public class KamuiNoJutsuPatch {
    static final String HANDLER = "net/narutomod/item/ItemJutsu$JutsuKeyHandler";
    static final String APPLY = "(Lnet/narutomod/item/ItemJutsu$Base;ZLnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Z";
    static final String HOOK = "(L" + HANDLER + ";Lnet/narutomod/item/ItemJutsu$Base;ZLnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)Z";

    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, 0);
        for (MethodNode m : cn.methods) {
            if (m.name.equals("nt$kamuiApply")) {
                System.out.println("nothing to patch (already patched?)");
                Files.write(Path.of(a[1]), Files.readAllBytes(Path.of(a[0])));
                return;
            }
        }
        int done = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("dispatchJutsuKey")) continue;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof MethodInsnNode mi && mi.getOpcode() == Opcodes.INVOKEINTERFACE && mi.owner.equals(HANDLER)
                        && mi.name.equals("apply") && mi.desc.equals(APPLY)) {
                    m.instructions.set(n, new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, "nt$kamuiApply", HOOK, false));
                    done++;
                }
            }
        }
        if (done == 0) throw new IllegalStateException("dispatchJutsuKey's handler calls not found");
        MethodNode h = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, "nt$kamuiApply", HOOK, null, null);
        InsnList c = h.instructions;
        LabelNode go = new LabelNode();
        c.add(new VarInsnNode(Opcodes.ILOAD, 2));
        c.add(new JumpInsnNode(Opcodes.IFEQ, go));
        c.add(new VarInsnNode(Opcodes.ALOAD, 4));
        c.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/entity/LivingEntity", "getPersistentData", "()Lnet/minecraft/nbt/CompoundTag;", false));
        c.add(new LdcInsnNode("kamui_intangible"));
        c.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/nbt/CompoundTag", "m_128471_", "(Ljava/lang/String;)Z", false));
        c.add(new JumpInsnNode(Opcodes.IFEQ, go));
        c.add(new InsnNode(Opcodes.ICONST_0));
        c.add(new InsnNode(Opcodes.IRETURN));
        c.add(go);
        c.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        c.add(new VarInsnNode(Opcodes.ALOAD, 0));
        c.add(new VarInsnNode(Opcodes.ALOAD, 1));
        c.add(new VarInsnNode(Opcodes.ILOAD, 2));
        c.add(new VarInsnNode(Opcodes.ALOAD, 3));
        c.add(new VarInsnNode(Opcodes.ALOAD, 4));
        c.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, HANDLER, "apply", APPLY, true));
        c.add(new InsnNode(Opcodes.IRETURN));
        h.maxStack = 5;
        h.maxLocals = 5;
        cn.methods.add(h);
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched " + done);
    }
}
