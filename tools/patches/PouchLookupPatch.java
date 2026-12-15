import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;

/**
 * Jutsu pouch (ninjatools 4.271.0): ShinobiCraft finds its items in your inventory through ProcedureUtils helpers.
 * Each helper below is renamed to nt$o$<name> and replaced by a wrapper: the original first, and only when it finds
 * nothing, net.homer.ninjatools.JutsuPouch.sc*(same args) (inside try/catch Throwable: a missing ninjatools just means
 * "not found", never a crash). getAllItemsOfSubType gets the pouch items appended.
 * Usage: java PouchLookupPatch <ProcedureUtils.class in> <out>
 */
public class PouchLookupPatch {
    static final String HOOK = "net/homer/ninjatools/JutsuPouch";
    static final String STACK = "net/minecraft/world/item/ItemStack";
    static final String PLAYER = "net/minecraft/world/entity/player/Player";

    /** name, desc, hook name, hook desc, kind (O = object or null, Z = boolean, L = list append). */
    static final String[][] TARGETS = {
        {"getItemStackIgnoreDurability", "(Lnet/minecraft/world/entity/player/Inventory;L" + STACK + ";)L" + STACK + ";",
            "scFindItem", "(Lnet/minecraft/world/entity/player/Inventory;L" + STACK + ";)L" + STACK + ";", "O"},
        {"getItemInMainInventory", "(L" + PLAYER + ";Lnet/minecraft/world/item/Item;)L" + STACK + ";",
            "scFindMain", "(L" + PLAYER + ";Lnet/minecraft/world/item/Item;)L" + STACK + ";", "O"},
        {"getMatchingItemStack", "(L" + PLAYER + ";L" + STACK + ";)L" + STACK + ";",
            "scFindMatching", "(L" + PLAYER + ";L" + STACK + ";)L" + STACK + ";", "O"},
        {"getMatchingItemstackIgnoreDurability", "(L" + PLAYER + ";L" + STACK + ";)L" + STACK + ";",
            "scFindExact", "(L" + PLAYER + ";L" + STACK + ";)L" + STACK + ";", "O"},
        {"hasAnyItemOfSubtype", "(L" + PLAYER + ";Ljava/lang/Class;)Z",
            "scAnySubtype", "(L" + PLAYER + ";Ljava/lang/Class;)Z", "Z"},
        {"getAllItemsOfSubType", "(L" + PLAYER + ";Ljava/lang/Class;)Ljava/util/List;",
            "scAddSubtype", "(L" + PLAYER + ";Ljava/lang/Class;Ljava/util/List;)V", "L"},
    };

    public static void main(String[] a) throws Exception {
        ClassNode cn = new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(a[0]))).accept(cn, 0);
        for (MethodNode m : cn.methods) {
            if (m.name.startsWith("nt$o$")) {
                System.out.println("nothing to patch (already patched?)");
                Files.write(Path.of(a[1]), Files.readAllBytes(Path.of(a[0])));
                return;
            }
        }
        List<MethodNode> added = new ArrayList<>();
        for (String[] t : TARGETS) {
            MethodNode orig = null;
            for (MethodNode m : cn.methods) {
                if (m.name.equals(t[0]) && m.desc.equals(t[1])) orig = m;
            }
            if (orig == null) throw new IllegalStateException("not found: " + t[0] + t[1]);
            int access = orig.access;
            orig.name = "nt$o$" + t[0];
            orig.access = (access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC;
            orig.invisibleAnnotations = null;
            orig.visibleAnnotations = null;
            MethodNode w = new MethodNode(access, t[0], t[1], orig.signature, null);
            Type[] args = Type.getArgumentTypes(t[1]);
            Object[] argLocals = new Object[args.length];
            for (int i = 0; i < args.length; i++) argLocals[i] = args[i].getInternalName();
            InsnList c = w.instructions;
            LabelNode ts = new LabelNode(), te = new LabelNode(), h = new LabelNode();
            switch (t[4]) {
                case "O" -> {
                    Object[] locals = Arrays.copyOf(argLocals, args.length + 1);
                    locals[args.length] = STACK;
                    loadArgs(c, args.length);
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, orig.name, t[1], false));
                    c.add(new VarInsnNode(Opcodes.ASTORE, args.length));
                    c.add(new VarInsnNode(Opcodes.ALOAD, args.length));
                    c.add(new JumpInsnNode(Opcodes.IFNULL, ts));
                    c.add(new VarInsnNode(Opcodes.ALOAD, args.length));
                    c.add(new InsnNode(Opcodes.ARETURN));
                    c.add(ts);
                    c.add(new FrameNode(Opcodes.F_FULL, locals.length, locals, 0, new Object[0]));
                    loadArgs(c, args.length);
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, t[2], t[3], false));
                    c.add(te);
                    c.add(new InsnNode(Opcodes.ARETURN));
                    c.add(h);
                    c.add(new FrameNode(Opcodes.F_FULL, locals.length, locals, 1, new Object[] {"java/lang/Throwable"}));
                    c.add(new InsnNode(Opcodes.POP));
                    c.add(new InsnNode(Opcodes.ACONST_NULL));
                    c.add(new InsnNode(Opcodes.ARETURN));
                    w.maxLocals = args.length + 1;
                }
                case "Z" -> {
                    loadArgs(c, args.length);
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, orig.name, t[1], false));
                    c.add(new JumpInsnNode(Opcodes.IFEQ, ts));
                    c.add(new InsnNode(Opcodes.ICONST_1));
                    c.add(new InsnNode(Opcodes.IRETURN));
                    c.add(ts);
                    c.add(new FrameNode(Opcodes.F_FULL, argLocals.length, argLocals, 0, new Object[0]));
                    loadArgs(c, args.length);
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, t[2], t[3], false));
                    c.add(te);
                    c.add(new InsnNode(Opcodes.IRETURN));
                    c.add(h);
                    c.add(new FrameNode(Opcodes.F_FULL, argLocals.length, argLocals, 1, new Object[] {"java/lang/Throwable"}));
                    c.add(new InsnNode(Opcodes.POP));
                    c.add(new InsnNode(Opcodes.ICONST_0));
                    c.add(new InsnNode(Opcodes.IRETURN));
                    w.maxLocals = args.length;
                }
                default -> {
                    Object[] locals = Arrays.copyOf(argLocals, args.length + 1);
                    locals[args.length] = "java/util/List";
                    LabelNode ret = new LabelNode();
                    loadArgs(c, args.length);
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name, orig.name, t[1], false));
                    c.add(new VarInsnNode(Opcodes.ASTORE, args.length));
                    c.add(ts);
                    loadArgs(c, args.length);
                    c.add(new VarInsnNode(Opcodes.ALOAD, args.length));
                    c.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, t[2], t[3], false));
                    c.add(te);
                    c.add(ret);
                    c.add(new FrameNode(Opcodes.F_FULL, locals.length, locals, 0, new Object[0]));
                    c.add(new VarInsnNode(Opcodes.ALOAD, args.length));
                    c.add(new InsnNode(Opcodes.ARETURN));
                    c.add(h);
                    c.add(new FrameNode(Opcodes.F_FULL, locals.length, locals, 1, new Object[] {"java/lang/Throwable"}));
                    c.add(new InsnNode(Opcodes.POP));
                    c.add(new VarInsnNode(Opcodes.ALOAD, args.length));
                    c.add(new InsnNode(Opcodes.ARETURN));
                    w.maxLocals = args.length + 1;
                }
            }
            w.tryCatchBlocks.add(new TryCatchBlockNode(ts, te, h, "java/lang/Throwable"));
            w.maxStack = args.length + 2;
            added.add(w);
        }
        cn.methods.addAll(added);
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Files.write(Path.of(a[1]), cw.toByteArray());
        System.out.println("patched " + added.size());
    }

    static void loadArgs(InsnList c, int n) {
        for (int i = 0; i < n; i++) c.add(new VarInsnNode(Opcodes.ALOAD, i));
    }
}
