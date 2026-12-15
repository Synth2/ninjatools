import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;

/**
 * Custom tailed beast cloaks (tools/beast_cloaks.py makes the textures):
 *  - ItemBijuCloak.getArmorTexture: prepends
 *      if (2 <= getTails(stack) <= 8 && 1 <= getCloakLevel(stack) <= 2)
 *          return "ninjatools:textures/cloak/b" + getTails(stack) + "_l" + getCloakLevel(stack) + ".png";
 *  - ModelBijuCloak.setCloakState: Kurama's fox ears only for Kurama (tails == 9; was: everyone but Shukaku).
 * Usage: java BeastCloakPatch <ItemBijuCloak.class in> <out> <ModelBijuCloak.class in> <out>
 */
public class BeastCloakPatch {
    static final String ITEM = "net/narutomod/item/ItemBijuCloak";
    static final String PREFIX = "ninjatools:textures/cloak/b";

    public static void main(String[] a) throws Exception {
        item(Path.of(a[0]), Path.of(a[1]));
        model(Path.of(a[2]), Path.of(a[3]));
    }

    static void item(Path in, Path out) throws Exception {
        ClassNode cn = read(in);
        boolean done = false;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("getArmorTexture")) continue;
            for (AbstractInsnNode n : m.instructions) {
                if (n instanceof LdcInsnNode l && PREFIX.equals(l.cst)) {
                    System.out.println("item already patched");
                    Files.write(out, Files.readAllBytes(in));
                    return;
                }
            }
            LabelNode skip = new LabelNode();
            InsnList p = new InsnList();
            check(p, "getTails", Opcodes.ICONST_2, Opcodes.IF_ICMPLT, skip);
            p.add(new VarInsnNode(Opcodes.ALOAD, 1));
            p.add(call("getTails"));
            p.add(new IntInsnNode(Opcodes.BIPUSH, 8));
            p.add(new JumpInsnNode(Opcodes.IF_ICMPGT, skip));
            check(p, "getCloakLevel", Opcodes.ICONST_1, Opcodes.IF_ICMPLT, skip);
            check(p, "getCloakLevel", Opcodes.ICONST_2, Opcodes.IF_ICMPGT, skip);
            String sb = "java/lang/StringBuilder";
            p.add(new TypeInsnNode(Opcodes.NEW, sb));
            p.add(new InsnNode(Opcodes.DUP));
            p.add(new LdcInsnNode(PREFIX));
            p.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, sb, "<init>", "(Ljava/lang/String;)V", false));
            p.add(new VarInsnNode(Opcodes.ALOAD, 1));
            p.add(call("getTails"));
            p.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(I)Ljava/lang/StringBuilder;", false));
            p.add(new LdcInsnNode("_l"));
            p.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
            p.add(new VarInsnNode(Opcodes.ALOAD, 1));
            p.add(call("getCloakLevel"));
            p.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(I)Ljava/lang/StringBuilder;", false));
            p.add(new LdcInsnNode(".png"));
            p.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
            p.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "toString", "()Ljava/lang/String;", false));
            p.add(new InsnNode(Opcodes.ARETURN));
            p.add(skip);
            p.add(new FrameNode(Opcodes.F_NEW, 5, new Object[]{ITEM, "net/minecraft/world/item/ItemStack",
                    "net/minecraft/world/entity/Entity", "net/minecraft/world/entity/EquipmentSlot", "java/lang/String"}, 0, new Object[0]));
            m.instructions.insert(p);
            done = true;
        }
        if (!done) throw new IllegalStateException("getArmorTexture not found");
        write(cn, out);
        System.out.println("item patched");
    }

    static void check(InsnList p, String getter, int constant, int jump, LabelNode skip) {
        p.add(new VarInsnNode(Opcodes.ALOAD, 1));
        p.add(call(getter));
        p.add(new InsnNode(constant));
        p.add(new JumpInsnNode(jump, skip));
    }

    static MethodInsnNode call(String name) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, ITEM, name, "(Lnet/minecraft/world/item/ItemStack;)I", false);
    }

    static void model(Path in, Path out) throws Exception {
        ClassNode cn = read(in);
        int changed = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("setCloakState")) continue;
            boolean afterEar = false;
            for (AbstractInsnNode n : m.instructions.toArray()) {
                if (n instanceof FieldInsnNode f && (f.name.equals("leftEar") || f.name.equals("rightEar"))) {
                    afterEar = true;
                    continue;
                }
                if (!afterEar) continue;
                // ... iload_1; iconst_1; if_icmpeq  ->  iload_1; bipush 9; if_icmpne  (visible only when tails == 9)
                if (n.getOpcode() == Opcodes.ICONST_1 && n.getPrevious() instanceof VarInsnNode v && v.var == 1
                        && n.getNext() != null && n.getNext().getOpcode() == Opcodes.IF_ICMPEQ) {
                    m.instructions.set(n.getNext(), new JumpInsnNode(Opcodes.IF_ICMPNE, ((JumpInsnNode) n.getNext()).label));
                    m.instructions.set(n, new IntInsnNode(Opcodes.BIPUSH, 9));
                    changed++;
                    afterEar = false;
                    if (changed == 2) break;
                }
            }
        }
        if (changed == 0) {
            System.out.println("model: nothing to change (already patched?)");
            Files.write(out, Files.readAllBytes(in));
            return;
        }
        if (changed != 2) throw new IllegalStateException("ears patched " + changed + " times");
        write(cn, out);
        System.out.println("model patched");
    }

    static ClassNode read(Path in) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(in)).accept(cn, ClassReader.EXPAND_FRAMES);
        return cn;
    }

    static void write(ClassNode cn, Path out) throws Exception {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        Files.write(out, cw.toByteArray());
    }
}
