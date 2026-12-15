import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/** Prepends to ItemBijuCloak.getArmorTexture: if (getTails(stack) == 2 && getCloakLevel(stack) == 2) return TEX; */
public class CloakPatch {
    static final String OWNER = "net/narutomod/item/ItemBijuCloak";
    static final String TEX = "ninjatools:textures/bijucloak_matatabi.png";

    public static void main(String[] a) throws Exception {
        byte[] in = Files.readAllBytes(Path.of(a[0]));
        ClassReader cr = new ClassReader(in);
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.EXPAND_FRAMES);
        boolean done = false;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("getArmorTexture")) continue;
            for (AbstractInsnNode n : m.instructions) {
                if (n instanceof LdcInsnNode l && TEX.equals(l.cst)) { System.out.println("already patched"); return; }
            }
            LabelNode skip = new LabelNode();
            InsnList p = new InsnList();
            p.add(new VarInsnNode(Opcodes.ALOAD, 1));
            p.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER, "getTails", "(Lnet/minecraft/world/item/ItemStack;)I", false));
            p.add(new InsnNode(Opcodes.ICONST_2));
            p.add(new JumpInsnNode(Opcodes.IF_ICMPNE, skip));
            p.add(new VarInsnNode(Opcodes.ALOAD, 1));
            p.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER, "getCloakLevel", "(Lnet/minecraft/world/item/ItemStack;)I", false));
            p.add(new InsnNode(Opcodes.ICONST_2));
            p.add(new JumpInsnNode(Opcodes.IF_ICMPNE, skip));
            p.add(new LdcInsnNode(TEX));
            p.add(new InsnNode(Opcodes.ARETURN));
            p.add(skip);
            p.add(new FrameNode(Opcodes.F_NEW, 5, new Object[]{OWNER, "net/minecraft/world/item/ItemStack",
                    "net/minecraft/world/entity/Entity", "net/minecraft/world/entity/EquipmentSlot", "java/lang/String"}, 0, new Object[0]));
            m.instructions.insert(p);
            done = true;
        }
        if (!done) throw new IllegalStateException("getArmorTexture not found");
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched");
    }
}
