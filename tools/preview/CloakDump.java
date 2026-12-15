import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector4f;

import java.lang.reflect.Method;
import java.util.List;

/** Dumps the beast cloak parts (BeastCloakLook.build) as quads in player-model pixels (y down), outside the game:
 *  one line per quad: tails, "head"/"body", then 4 corners x y z. Usage: java CloakDump > quads.txt */
public class CloakDump {
    public static void main(String[] a) throws Exception {
        Class<?> look = Class.forName("net.homer.ninjatools.BeastCloakLook");
        Method build = look.getDeclaredMethod("build", int.class);
        build.setAccessible(true);
        for (int t = 2; t <= 8; t++) {
            Object parts = build.invoke(null, t);
            for (String where : new String[]{"head", "body"}) {
                Method m = parts.getClass().getDeclaredMethod(where);
                m.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<ModelPart> list = (List<ModelPart>) m.invoke(parts);
                for (ModelPart p : list) {
                    PoseStack ps = new PoseStack();
                    ps.m_85841_(16.0F, 16.0F, 16.0F);
                    Rec r = new Rec(t, where, ps);
                    p.m_104301_(ps, r, 0, 0);
                }
            }
        }
    }

    static final class Rec implements VertexConsumer {
        final int t; final String w; final PoseStack ps;
        final StringBuilder sb = new StringBuilder(); int n;
        Rec(int t, String w, PoseStack ps) { this.t = t; this.w = w; this.ps = ps; }
        public VertexConsumer m_5483_(double x, double y, double z) {
            if (n == 0) sb.append(t).append(' ').append(w);
            sb.append(String.format(" %.3f %.3f %.3f", x, y, z));
            return this;
        }
        public VertexConsumer m_6122_(int r, int g, int b, int al) { return this; }
        public VertexConsumer m_7421_(float u, float v) { return this; }
        public VertexConsumer m_7122_(int u, int v) { return this; }
        public VertexConsumer m_7120_(int u, int v) { return this; }
        public VertexConsumer m_5601_(float x, float y, float z) { return this; }
        public void m_5752_() { if (++n == 4) { System.out.println(sb); sb.setLength(0); n = 0; } }
        public void m_7404_(int r, int g, int b, int al) { }
        public void m_141991_() { }
    }
}
