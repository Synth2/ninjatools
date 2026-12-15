import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;

/** Dumps baked models as textured quads (player-model pixels, y down) outside the game, one line per quad:
 *  model, part path, then 4 x (x y z u v). Models: player (vanilla 64x64 skin), robe (SC ModelSixPathRobe),
 *  dojutsu (SC ModelDojutsu). Usage: java ModelDump > quads.txt */
public class ModelDump {
    static Field children;

    public static void main(String[] a) throws Exception {
        for (Field f : ModelPart.class.getDeclaredFields()) {
            if (Map.class.isAssignableFrom(f.getType())) { children = f; f.setAccessible(true); }
        }
        MeshDefinition pm = null;
        for (Method m : PlayerModel.class.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == MeshDefinition.class && m.getParameterCount() == 2) {
                pm = (MeshDefinition) m.invoke(null, CubeDeformation.f_171458_, false);
            }
        }
        dump("player", LayerDefinition.m_171565_(pm, 64, 64).m_171564_());
        for (String[] s : new String[][]{{"robe", "net.narutomod.client.model.ModelSixPathRobe"}, {"dojutsu", "net.narutomod.client.model.ModelDojutsu"}}) {
            Class<?> c = Class.forName(s[1]);
            LayerDefinition ld = (LayerDefinition) c.getMethod("createBodyLayer").invoke(null);
            dump(s[0], ld.m_171564_());
        }
    }

    static void dump(String model, ModelPart root) throws Exception {
        PoseStack ps = new PoseStack();
        ps.m_85841_(16.0F, 16.0F, 16.0F);
        walk(model, "", root, ps);
    }

    @SuppressWarnings("unchecked")
    static void walk(String model, String path, ModelPart p, PoseStack ps) throws Exception {
        Map<String, ModelPart> kids = (Map<String, ModelPart>) children.get(p);
        boolean[] was = new boolean[kids.size()];
        int i = 0;
        for (ModelPart k : kids.values()) { was[i++] = k.f_104207_; k.f_104207_ = false; }
        p.f_104207_ = true;
        p.m_104301_(ps, new Rec(model, path.isEmpty() ? "root" : path), 0, 0);
        i = 0;
        for (ModelPart k : kids.values()) { k.f_104207_ = was[i++]; }
        ps.m_85836_();
        p.m_104299_(ps);
        for (Map.Entry<String, ModelPart> e : kids.entrySet()) {
            walk(model, path.isEmpty() ? e.getKey() : path + "/" + e.getKey(), e.getValue(), ps);
        }
        ps.m_85849_();
    }

    static final class Rec implements VertexConsumer {
        final String head; final StringBuilder sb = new StringBuilder(); int n;
        Rec(String model, String path) { head = model + " " + path; }
        public VertexConsumer m_5483_(double x, double y, double z) {
            if (n == 0) sb.append(head);
            sb.append(String.format(" %.3f %.3f %.3f", x, y, z));
            return this;
        }
        public VertexConsumer m_6122_(int r, int g, int b, int al) { return this; }
        public VertexConsumer m_7421_(float u, float v) { sb.append(String.format(" %.5f %.5f", u, v)); return this; }
        public VertexConsumer m_7122_(int u, int v) { return this; }
        public VertexConsumer m_7120_(int u, int v) { return this; }
        public VertexConsumer m_5601_(float x, float y, float z) { return this; }
        public void m_5752_() { if (++n == 4) { System.out.println(sb); sb.setLength(0); n = 0; } }
        public void m_7404_(int r, int g, int b, int al) { }
        public void m_141991_() { }
        public void m_7878_(float x, float y, float z, float r, float g, float b, float al, float u, float v, int o, int l, float nx, float ny, float nz) {
            m_5483_(x, y, z); m_7421_(u, v); m_5752_();
        }
    }
}
