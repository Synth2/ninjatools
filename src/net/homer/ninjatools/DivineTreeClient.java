package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Divine Tree on screen (DivineTree): bark-textured tubes (vanilla oak log bark, tinted pale like the God Tree's)
 * - the TRUNK behind the caster (target -1): rising, a little twisted, a bud at its top that blooms into white petals
 *   when the roots crush;
 * - the ROOTS (target = an entity): bursting out of the ground at their origin, arcing over to the target as they grow
 *   (a curve that follows them), then coiling round them from feet to head into a cocoon; at the end they wither (thin
 *   and sink back).
 * Follows DivineTree's timeline (BURST, REACH, WRAP, DRAIN, WITHER).
 *
 * SRG names: m_91258_ getTextureAtlas, f_39692_ BLOCK_ATLAS, m_118409_..m_118412_ sprite U0/U1/V0/V1, m_110473_
 * entityTranslucent, m_110502_ lightning, m_109541_ getLightColor, m_6815_ getEntity, m_20318_ getPosition.
 */
final class DivineTreeClient {
    /** ShinobiCraft's Wood Release bark (its own texture: repeats along the strands). */
    private static final ResourceLocation BARK = new ResourceLocation("narutomod", "textures/woodblock.png");
    private static final int SIDES = 10;
    /** As tall as the world lets it (the user's reference: it's colossal), 5 strands braided, 10 roots like rivers. */
    private static final float TRUNK_MAX = 200.0F;
    private static final int STRANDS = 5;
    private static final int BIG_ROOTS = 10;
    private static final float GROW = 30.0F;

    private record Root(int target, Vec3 origin, double start, int life) {
    }

    private static final List<Root> ROOTS = new ArrayList<>();

    private DivineTreeClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, DivineTreeClient::onRender);
    }

    static void add(int target, double x, double y, double z, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            ROOTS.add(new Root(target, new Vec3(x, y, z), mc.f_91073_.m_46467_(), ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ROOTS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            ROOTS.clear();
            return;
        }
        TextureAtlasSprite bark = null;
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(BARK);
        Matrix4f m = stack.m_85850_().m_252922_();
        Matrix3f n = stack.m_85850_().m_252943_();
        try {
            for (Iterator<Root> it = ROOTS.iterator(); it.hasNext(); ) {
                Root r = it.next();
                float age = EffectTime.age(r.start, now);
                if (age > r.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                int light = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(r.origin.f_82479_, r.origin.f_82480_ + 1.0D, r.origin.f_82481_));
                float wither = age > r.life - DivineTree.WITHER ? (age - (r.life - DivineTree.WITHER)) / DivineTree.WITHER : 0.0F;
                if (r.target < 0) {
                    tree(mc, buffers.m_6299_(type), m, n, r, age, cam, wither);
                    continue;
                }
                Entity e = mc.f_91073_.m_6815_(r.target);
                if (e == null) {
                    continue;
                }
                root(buffers.m_6299_(type), m, n, bark, r, e.m_20318_(partial), e.m_20206_(), age, cam, light, wither);
            }
        } finally {
            buffers.m_109912_(type);
        }
        // The bloom, drawn last (additive).
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Root r : ROOTS) {
            float age = EffectTime.age(r.start, now);
            float bloomAt = DivineTree.BURST + DivineTree.REACH + DivineTree.WRAP + DivineTree.DRAIN;
            if (r.target < 0 && age > GROW) {
                float open = age > bloomAt - 4 ? Math.min(1.0F, (age - bloomAt + 4) / 10.0F) : 0.0F;
                bloom(glow, m, r, open, cam, age > r.life - 6 ? (r.life - age) / 6.0F : 1.0F);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static float height(Root r) {
        return Math.max(40.0F, Math.min(TRUNK_MAX, 312.0F - (float) r.origin.f_82480_));
    }

    /** The God Tree: a braid of STRANDS twisting up to its full height, BIG_ROOTS roots running out across the land. */
    private static void tree(Minecraft mc, VertexConsumer out, Matrix4f m, Matrix3f n, Root r, float age, Vec3 cam, float wither) {
        float g = Math.min(1.0F, age / GROW);
        g = 1.0F - (1.0F - g) * (1.0F - g) * (1.0F - g);
        float h = height(r) * g;
        float alpha = 1.0F - wither;
        int light = 15 << 20 | 10 << 4;
        Vector3f base = new Vector3f((float) (r.origin.f_82479_ - cam.f_82479_), (float) (r.origin.f_82480_ - cam.f_82480_) - 2.0F,
                (float) (r.origin.f_82481_ - cam.f_82481_));
        int steps = 60;
        for (int sIdx = 0; sIdx < STRANDS; sIdx++) {
            double a0 = sIdx * Math.PI * 2.0D / STRANDS;
            List<Vector3f> pts = new ArrayList<>();
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                float spread = 7.0F * (1.0F - t) * (1.0F - t) + 1.8F;
                double a = a0 + t * Math.PI * 2.0D * 3.5D;
                // A slow lean, like the reference's.
                float lean = (float) Math.sin(t * 1.4F) * 0.08F * h;
                pts.add(new Vector3f(base).add((float) Math.cos(a) * spread + lean, t * h, (float) Math.sin(a) * spread + lean * 0.4F));
            }
            tube(out, m, n, pts, 5.5F, 1.4F, light, alpha, 10.0F);
        }
        // The roots: out from the foot in every direction, two strands braided, hugging the ground, fading into it.
        long seed = (long) (r.origin.f_82479_ * 31.0D + r.origin.f_82481_ * 17.0D);
        java.util.Random rnd = new java.util.Random(seed);
        float reach = Math.min(1.0F, age / (GROW * 1.2F));
        for (int k = 0; k < BIG_ROOTS; k++) {
            double ang = k * Math.PI * 2.0D / BIG_ROOTS + rnd.nextDouble() * 0.4D;
            float len = (80.0F + rnd.nextFloat() * 60.0F) * reach;
            float bend = (rnd.nextFloat() - 0.5F) * 0.6F;
            for (int sIdx = 0; sIdx < 2; sIdx++) {
                List<Vector3f> pts = new ArrayList<>();
                int rs = 40;
                for (int i = 0; i <= rs; i++) {
                    float t = i / (float) rs;
                    double a = ang + bend * t;
                    float dist = 4.0F + t * len;
                    float wx = (float) (r.origin.f_82479_ + Math.cos(a) * dist);
                    float wz = (float) (r.origin.f_82481_ + Math.sin(a) * dist);
                    int gy = mc.f_91073_.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(wx),
                            (int) Math.floor(wz));
                    float hump = (float) Math.sin(t * Math.PI) * 6.0F * (1.0F - t * 0.5F) + (1.0F - t) * 8.0F;
                    double twist = sIdx * Math.PI + t * Math.PI * 2.0D * 4.0D;
                    float off = 2.2F * (1.0F - t) + 0.5F;
                    Vector3f side = new Vector3f((float) -Math.sin(a), 0.0F, (float) Math.cos(a));
                    pts.add(new Vector3f(wx - (float) cam.f_82479_, gy - (float) cam.f_82480_ + hump - 1.0F, wz - (float) cam.f_82481_)
                            .add(new Vector3f(side).mul((float) Math.cos(twist) * off)).add(0.0F, (float) Math.sin(twist) * off, 0.0F));
                }
                tube(out, m, n, pts, 3.4F, 0.4F, light, alpha, 8.0F);
            }
        }
    }

    /** The blue bud at the top (additive), opening into petals at the bloom. */
    private static void bloom(VertexConsumer out, Matrix4f m, Root r, float open, Vec3 cam, float fade) {
        float h = height(r);
        float lean = (float) Math.sin(1.4F) * 0.08F * h;
        Vector3f top = new Vector3f((float) (r.origin.f_82479_ - cam.f_82479_) + lean, (float) (r.origin.f_82480_ - cam.f_82480_) - 2.0F + h,
                (float) (r.origin.f_82481_ - cam.f_82481_) + lean * 0.4F);
        int petals = 9;
        for (int i = 0; i < petals; i++) {
            double a = i * Math.PI * 2.0D / petals;
            Vector3f out1 = new Vector3f((float) Math.cos(a), 0.0F, (float) Math.sin(a));
            Vector3f side = new Vector3f(-out1.z, 0.0F, out1.x).mul(3.0F);
            // Closed: standing up round the top; open: laid out wide.
            float len = 10.0F;
            Vector3f dir = new Vector3f(out1).mul(open).add(0.0F, 1.0F - open * 0.8F, 0.0F).normalize();
            Vector3f tip = new Vector3f(top).add(new Vector3f(dir).mul(len));
            Vector3f mid = new Vector3f(top).add(new Vector3f(dir).mul(len * 0.5F)).add(new Vector3f(out1).mul(1.5F));
            v(out, m, top, 0.55F, 0.85F, 1.0F, 0.9F * fade);
            v(out, m, new Vector3f(mid).sub(side), 0.3F, 0.55F, 1.0F, 0.7F * fade);
            v(out, m, tip, 0.8F, 0.95F, 1.0F, 0.5F * fade);
            v(out, m, new Vector3f(mid).add(side), 0.3F, 0.55F, 1.0F, 0.7F * fade);
        }
    }

    private static void v(VertexConsumer out, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, b, a).m_5752_();
    }

    /** A root: out of the ground at its origin, arcing over to them, then coiling round them. */
    private static void root(VertexConsumer out, Matrix4f m, Matrix3f n, TextureAtlasSprite unused, Root r, Vec3 at, float height, float age, Vec3 cam,
                             int light, float wither) {
        float k = (age - DivineTree.BURST) / DivineTree.REACH;
        if (k <= 0.0F) {
            return;
        }
        Vector3f p0 = new Vector3f((float) (r.origin.f_82479_ - cam.f_82479_), (float) (r.origin.f_82480_ - cam.f_82480_) - 1.5F,
                (float) (r.origin.f_82481_ - cam.f_82481_));
        Vector3f p2 = new Vector3f((float) (at.f_82479_ - cam.f_82479_), (float) (at.f_82480_ - cam.f_82480_) + 0.3F, (float) (at.f_82481_ - cam.f_82481_));
        float dist = new Vector3f(p2).sub(p0).length();
        Vector3f p1 = new Vector3f(p0).add(p2).mul(0.5F).add(0.0F, dist * 0.45F + 2.0F, 0.0F);
        List<Vector3f> pts = new ArrayList<>();
        float reach = Math.min(1.0F, k);
        int steps = 18;
        for (int i = 0; i <= steps; i++) {
            float t = reach * i / steps;
            float a = (1.0F - t) * (1.0F - t);
            float b = 2.0F * (1.0F - t) * t;
            float c = t * t;
            pts.add(new Vector3f(p0).mul(a).add(new Vector3f(p1).mul(b)).add(new Vector3f(p2).mul(c)));
        }
        // Then round them, feet to head.
        float wrap = Math.max(0.0F, Math.min(1.0F, (age - DivineTree.BURST - DivineTree.REACH) / DivineTree.WRAP));
        if (wrap > 0.0F) {
            int coil = 16;
            float turns = 2.5F;
            float phase = (float) Math.atan2(p0.z - p2.z, p0.x - p2.x);
            for (int i = 1; i <= coil * wrap; i++) {
                float t = i / (float) coil;
                double a = phase + t * turns * Math.PI * 2.0D;
                float rad = 0.75F - 0.15F * t;
                pts.add(new Vector3f(p2.x + (float) Math.cos(a) * rad, p2.y - 0.3F + t * height, p2.z + (float) Math.sin(a) * rad));
            }
        }
        tube(out, m, n, pts, 0.8F * (1.0F - wither * 0.7F), 0.35F, light, 1.0F - wither, 3.0F);
    }

    /** A tube along pts, radius r0 at the start to r1 at the end, bark all round (repeating every vScale blocks). */
    private static void tube(VertexConsumer out, Matrix4f m, Matrix3f n, List<Vector3f> pts, float r0, float r1, int light, float alpha, float vScale) {
        if (pts.size() < 2 || alpha <= 0.01F) {
            return;
        }
        Vector3f[] prevRing = null;
        Vector3f[] prevN = null;
        float along = 0.0F;
        float prevV = 0.0F;
        for (int i = 0; i < pts.size(); i++) {
            Vector3f c = pts.get(i);
            if (i > 0) {
                along += new Vector3f(c).sub(pts.get(i - 1)).length();
            }
            Vector3f d = i < pts.size() - 1 ? new Vector3f(pts.get(i + 1)).sub(c) : new Vector3f(c).sub(pts.get(i - 1));
            if (d.lengthSquared() < 1.0E-8F) {
                d.set(0.0F, 1.0F, 0.0F);
            }
            d.normalize();
            Vector3f a = Math.abs(d.y) < 0.9F ? new Vector3f(d).cross(0.0F, 1.0F, 0.0F).normalize() : new Vector3f(d).cross(1.0F, 0.0F, 0.0F).normalize();
            Vector3f b = new Vector3f(d).cross(a).normalize();
            float rad = r0 + (r1 - r0) * i / (pts.size() - 1.0F);
            Vector3f[] ring = new Vector3f[SIDES + 1];
            Vector3f[] norm = new Vector3f[SIDES + 1];
            for (int j = 0; j <= SIDES; j++) {
                double ang = j * Math.PI * 2.0D / SIDES;
                norm[j] = new Vector3f(a).mul((float) Math.cos(ang)).add(new Vector3f(b).mul((float) Math.sin(ang)));
                ring[j] = new Vector3f(norm[j]).mul(rad).add(c);
            }
            float v = along / vScale;
            if (prevRing != null) {
                for (int j = 0; j < SIDES; j++) {
                    float ua = j / (float) SIDES * 2.0F;
                    float ub = (j + 1) / (float) SIDES * 2.0F;
                    vert(out, m, n, prevRing[j], prevN[j], ua, prevV, light, alpha);
                    vert(out, m, n, prevRing[j + 1], prevN[j + 1], ub, prevV, light, alpha);
                    vert(out, m, n, ring[j + 1], norm[j + 1], ub, v, light, alpha);
                    vert(out, m, n, ring[j], norm[j], ua, v, light, alpha);
                }
            }
            prevRing = ring;
            prevN = norm;
            prevV = v;
        }
    }

    private static void vert(VertexConsumer out, Matrix4f m, Matrix3f n, Vector3f p, Vector3f nn, float u, float v, int light, float alpha) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(0.62F, 0.74F, 0.7F, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_).m_85969_(light)
                .m_252939_(n, nn.x, nn.y, nn.z).m_5752_();
    }
}
