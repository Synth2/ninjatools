package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Rasengan x Chidori's fusion on screen (RasenganChidori, reworked with the Rasengan and Chidori remakes): a sphere
 * growing round the target from START to END over the fuse, its Rasengan half a blue chakra hemisphere with chakra
 * bands swirling over it (the RasenganLook style), its Chidori half crackling with drawn lightning out to its surface
 * (ChidoriLook's bolts), and where they meet a bright spinning seam. Additive light. Sent by NinjaNet.RcFusion.
 *
 * SRG names: m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex, m_90583_ getPosition.
 */
final class RasenganChidoriClient {
    private record Fusion(Vec3 at, Vector3f side, long start, int life, float from, float to) {
    }

    private static final List<Fusion> FUSIONS = new ArrayList<>();

    private RasenganChidoriClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, RasenganChidoriClient::onRender);
    }

    static void add(double x, double y, double z, double sideX, double sideZ, int ticks, float from, float to) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            Vector3f side = new Vector3f((float) sideX, 0.0F, (float) sideZ);
            if (side.lengthSquared() < 1.0E-6F) {
                side.set(1.0F, 0.0F, 0.0F);
            }
            FUSIONS.add(new Fusion(new Vec3(x, y, z), side.normalize(), mc.f_91073_.m_46467_(), ticks, from, to));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FUSIONS.isEmpty() && CLASHES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FUSIONS.clear();
            CLASHES.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Matrix4f m = stack.m_85850_().m_252922_();
        try {
            drawClashes(buffers, m, cam, now, event.getPartialTick());
            for (Iterator<Fusion> it = FUSIONS.iterator(); it.hasNext(); ) {
                Fusion f = it.next();
                float age = EffectTime.age(f.start, now, event.getPartialTick());
                if (age > f.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                draw(buffers, m, f, age, cam);
            }
        } finally {
            buffers.m_109912_(RenderType.m_110502_());
            buffers.m_109912_(RenderType.m_269166_());
        }
    }

    private static void draw(MultiBufferSource buffers, Matrix4f m, Fusion f, float age, Vec3 cam) {
        float k = Math.min(1.0F, age / f.life);
        float r = f.from + (f.to - f.from) * (1.0F - (1.0F - k) * (1.0F - k));
        Vector3f c = new Vector3f((float) (f.at.f_82479_ - cam.f_82479_), (float) (f.at.f_82480_ - cam.f_82480_),
                (float) (f.at.f_82481_ - cam.f_82481_));
        halfRasengan(buffers, m, c, f.side, r, age);
        halfChidori(buffers, m, c, new Vector3f(f.side).negate(), r, age, (long) f.start);
        seam(buffers, m, c, f.side, r, age);
    }

    /** The Rasengan's half (toward `s`): blue hemispheres, chakra bands swirling over it. */
    static void halfRasengan(MultiBufferSource buffers, Matrix4f m, Vector3f c, Vector3f s, float r, float age) {
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        hemisphere(out, m, c, s, r, 0.25F, 0.5F, 1.0F, 0.28F);
        hemisphere(out, m, c, s, r * 0.55F, 0.75F, 0.9F, 1.0F, 0.35F);
        for (int i = 0; i < 10; i++) {
            Quaternionf q = new Quaternionf().rotationY(i * 2.399F).rotateX(i * 1.13F + 0.4F);
            band(out, m, c, s, q, r * (0.75F + 0.25F * ((i * 37) % 10) / 10.0F), r * 0.02F, age * (0.4F + 0.1F * (i % 4)) + i, 3.4F);
        }
    }

    /** The Chidori's half (toward `s`): lightning crackling from the middle out to its surface. */
    static void halfChidori(MultiBufferSource buffers, Matrix4f m, Vector3f c, Vector3f s, float r, float age, long seed) {
        Random rnd = new Random((long) (age / 2.0F) * 7919L + seed);
        List<Vector3f[]> lines = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            Vector3f d = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize();
            if (d.dot(s) < 0.0F) {
                d.sub(new Vector3f(s).mul(2.0F * d.dot(s)));
            }
            ChidoriLook.jagged(c, new Vector3f(d).mul(r * (0.7F + 0.3F * rnd.nextFloat())).add(c), rnd, lines, true);
        }
        ChidoriLook.stroke(buffers, m, lines, new Vector3f(0.0F, 0.0F, 0.0F), false, 1.0F);
    }

    /** Where they meet: a bright ring in the plane between the halves (across `s`), spinning. */
    static void seam(MultiBufferSource buffers, Matrix4f m, Vector3f c, Vector3f s, float r, float age) {
        Vector3f u = new Vector3f(s).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-6F) {
            u.set(0.0F, 0.0F, 1.0F);
        }
        u.normalize();
        Vector3f w = new Vector3f(0.0F, 1.0F, 0.0F);
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        int segs = 40;
        for (int i = 0; i < segs; i++) {
            float a0 = age * 0.5F + i * (float) (Math.PI * 2.0D / segs);
            float a1 = age * 0.5F + (i + 1) * (float) (Math.PI * 2.0D / segs);
            Vector3f p0 = new Vector3f(u).mul((float) Math.cos(a0) * r).add(new Vector3f(w).mul((float) Math.sin(a0) * r)).add(c);
            Vector3f p1 = new Vector3f(u).mul((float) Math.cos(a1) * r).add(new Vector3f(w).mul((float) Math.sin(a1) * r)).add(c);
            Vector3f in0 = new Vector3f(p0).sub(c).mul(0.9F).add(c);
            Vector3f in1 = new Vector3f(p1).sub(c).mul(0.9F).add(c);
            quad(out, m, p0, p1, in1, in0, 1.0F, 1.0F, 1.0F, 0.7F);
        }
    }

    // ---- The jutsu clash (JutsuClash): the two jutsus meeting between the two of them ---------------------------------

    static final int RASENGAN = 0;
    static final int CHIDORI = 1;

    private static final class Clash {
        int a;
        int b;
        int aType;
        int bType;
        long start;
        long end;
        int total;
        float lead;
    }

    private static final java.util.Map<Long, Clash> CLASHES = new java.util.HashMap<>();

    /** Start or update a clash: each side's jutsu type, ticks left of `total`, how far the meeting point has moved toward b. */
    static void clash(int a, int b, int aType, int bType, int left, int total, float lead) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        long now = mc.f_91073_.m_46467_();
        Clash cl = CLASHES.computeIfAbsent(a * 100003L + b, k -> {
            Clash n = new Clash();
            n.start = now;
            return n;
        });
        cl.a = a;
        cl.b = b;
        cl.aType = aType;
        cl.bType = bType;
        cl.total = total;
        cl.lead = lead;
        cl.end = now + left;
    }

    private static void drawClashes(MultiBufferSource buffers, Matrix4f m, Vec3 cam, long now, float partial) {
        Minecraft mc = Minecraft.m_91087_();
        for (Iterator<Clash> it = CLASHES.values().iterator(); it.hasNext(); ) {
            Clash cl = it.next();
            net.minecraft.world.entity.Entity ea = mc.f_91073_.m_6815_(cl.a);
            net.minecraft.world.entity.Entity eb = mc.f_91073_.m_6815_(cl.b);
            if (ea == null || eb == null || EffectTime.age(cl.end, now, partial) > 0.0F) {
                it.remove();
                continue;
            }
            float age = EffectTime.age(cl.start, now, partial);
            Vec3 pa = ea.m_20318_(partial);
            Vec3 pb = eb.m_20318_(partial);
            Vec3 d = new Vec3(pb.f_82479_ - pa.f_82479_, 0.0D, pb.f_82481_ - pa.f_82481_);
            d = d.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : d.m_82541_();
            Vec3 mid = pa.m_82549_(pb).m_82490_(0.5D).m_82549_(d.m_82490_(cl.lead)).m_82520_(0.0D, 1.2D, 0.0D);
            Vector3f c = new Vector3f((float) (mid.f_82479_ - cam.f_82479_), (float) (mid.f_82480_ - cam.f_82480_), (float) (mid.f_82481_ - cam.f_82481_));
            Vector3f toB = new Vector3f((float) d.f_82479_, 0.0F, (float) d.f_82481_);
            Vector3f toA = new Vector3f(toB).negate();
            float k = Math.min(1.0F, age / Math.max(1, cl.total));
            float r = 0.9F + 1.6F * k;
            half(buffers, m, c, toA, r, age, cl.aType, cl.a);
            half(buffers, m, c, toB, r, age, cl.bType, cl.b);
            seam(buffers, m, c, toB, r, age);
            // Shockwaves rolling out along the ground.
            float ground = (float) (Math.min(pa.f_82480_, pb.f_82480_) + 0.05D - cam.f_82480_);
            for (int w = 0; w < 2; w++) {
                float phase = ((age + w * 5.0F) % 10.0F) / 10.0F;
                groundRing(buffers, m, c.x, ground, c.z, 0.5F + 5.0F * phase, 1.0F - phase);
            }
        }
    }

    private static void half(MultiBufferSource buffers, Matrix4f m, Vector3f c, Vector3f side, float r, float age, int type, long seed) {
        if (type == CHIDORI) {
            halfChidori(buffers, m, c, side, r, age, seed);
        } else {
            halfRasengan(buffers, m, c, side, r, age);
        }
    }

    private static void groundRing(MultiBufferSource buffers, Matrix4f m, float x, float y, float z, float r, float alpha) {
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0D / segs;
            double a1 = (i + 1) * Math.PI * 2.0D / segs;
            Vector3f o0 = new Vector3f(x + (float) Math.cos(a0) * r, y, z + (float) Math.sin(a0) * r);
            Vector3f o1 = new Vector3f(x + (float) Math.cos(a1) * r, y, z + (float) Math.sin(a1) * r);
            Vector3f i0 = new Vector3f(x + (float) Math.cos(a0) * r * 0.85F, y, z + (float) Math.sin(a0) * r * 0.85F);
            Vector3f i1 = new Vector3f(x + (float) Math.cos(a1) * r * 0.85F, y, z + (float) Math.sin(a1) * r * 0.85F);
            quad(out, m, o0, o1, i1, i0, 0.8F, 0.9F, 1.0F, 0.5F * alpha);
        }
    }

    /** The half of a sphere on the `side` side, see-through. */
    private static void hemisphere(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f side, float r, float red, float green, float blue,
                                   float alpha) {
        int stacks = 10;
        int slices = 16;
        // Built round `side` as its pole: polar 0..90 degrees.
        Vector3f u = new Vector3f(side).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-6F) {
            u.set(0.0F, 0.0F, 1.0F);
        }
        u.normalize();
        Vector3f w = new Vector3f(side).cross(u).normalize();
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                Vector3f[] p = new Vector3f[4];
                int[][] k = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int n = 0; n < 4; n++) {
                    double polar = Math.PI / 2.0D * k[n][0] / stacks;
                    double around = Math.PI * 2.0D * k[n][1] / slices;
                    p[n] = new Vector3f(side).mul((float) Math.cos(polar))
                            .add(new Vector3f(u).mul((float) (Math.sin(polar) * Math.cos(around))))
                            .add(new Vector3f(w).mul((float) (Math.sin(polar) * Math.sin(around)))).mul(r).add(c);
                }
                quad(out, m, p[0], p[1], p[2], p[3], red, green, blue, alpha);
            }
        }
    }

    /** A chakra band on the Rasengan half: an arc of a great circle (tilted by q), only where it's on that half. */
    private static void band(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f side, Quaternionf q, float r, float width, float start,
                             float len) {
        int segs = 24;
        Vector3f n = q.transform(new Vector3f(0.0F, 1.0F, 0.0F)).mul(width);
        for (int i = 0; i < segs; i++) {
            float a0 = start - len * i / segs;
            float a1 = start - len * (i + 1) / segs;
            Vector3f d0 = q.transform(new Vector3f((float) Math.cos(a0), 0.0F, (float) Math.sin(a0)));
            Vector3f d1 = q.transform(new Vector3f((float) Math.cos(a1), 0.0F, (float) Math.sin(a1)));
            if (d0.dot(side) < 0.0F || d1.dot(side) < 0.0F) {
                continue;
            }
            Vector3f p0 = new Vector3f(d0).mul(r).add(c);
            Vector3f p1 = new Vector3f(d1).mul(r).add(c);
            float alpha = 0.7F * (1.0F - i / (float) segs);
            quad(out, m, new Vector3f(p0).sub(n), new Vector3f(p1).sub(n), new Vector3f(p1).add(n), new Vector3f(p0).add(n), 0.6F, 0.85F, 1.0F,
                    alpha);
        }
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f cc, Vector3f d, float r, float g, float bl,
                             float alpha) {
        Vector3f[] q = {a, b, cc, d};
        for (Vector3f p : q) {
            out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, bl, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(r, g, bl, alpha).m_5752_();
        }
    }
}
