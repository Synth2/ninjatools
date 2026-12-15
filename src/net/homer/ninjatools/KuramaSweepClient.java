package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Chakra Tail Sweep's look (KuramaSweep; Storm 4 clip, preview tools/preview/arm_sweep_v2.py). One packet starts it;
 * everything is timed from its arrival, around the owner (feet, facing the target) and the target's chest, both live:
 * - windup: 9 chakra tails fan out from the lower back;
 * - sweep: a bundle of 4 tails, rooted at the lower back, their tips riding a wide low arc that crosses the screen
 *   (from your left, round in front, up through them), slow start then a whip, 2 fading ghost copies behind;
 * - each claw: an arm shoots out from the right shoulder with an open hand (4 fingers + thumb), the rake is a spotted
 *   yellow chakra smear on them, then 4 parallel claw marks (orange, dark core, tapered) across them, fading.
 * Flames are additive (lightning render type) over a soft translucent orange body (so they still show in daylight);
 * the dark spots and claw cores are a translucent pass on top. Logged once per sweep as "[ninjatools/armsweep] drawn".
 *
 * SRG: m_91087_ getInstance, f_91073_ level, m_46467_ getGameTime, m_6815_ getEntity, m_20318_ getPosition(partial),
 * m_20206_ getBbHeight, m_90583_ Camera.getPosition, m_85850_ last, m_252922_ pose, m_91269_ renderBuffers,
 * m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_110502_ lightning, m_269166_ debugQuads,
 * m_252986_ vertex, m_85950_ color, m_5752_ endVertex.
 */
final class KuramaSweepClient {
    private record Sweep(int owner, int target, long start) {
    }

    private static final Map<Integer, Sweep> SWEEPS = new HashMap<>();
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/armsweep");

    /** Local frame: x = owner's left, y = up, z = toward the target. */
    private static final Vec3 TAIL_ROOT = new Vec3(0.0D, 0.85D, -0.25D);
    private static final Vec3 SHOULDER = new Vec3(-0.35D, 1.45D, 0.0D);
    private static final double CAMERA_SKIP = 0.9D;

    private KuramaSweepClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, KuramaSweepClient::onRender);
    }

    static void set(int owner, int target, boolean on) {
        Minecraft mc = Minecraft.m_91087_();
        if (!on || mc.f_91073_ == null) {
            SWEEPS.remove(owner);
            return;
        }
        SWEEPS.put(owner, new Sweep(owner, target, mc.f_91073_.m_46467_()));
        LOG.info("drawn: owner {} target {}", owner, target);
    }

    // ---- per-frame state -----------------------------------------------------------------------

    /** The quads of this frame, by pass. */
    private static final List<float[]> BODY = new ArrayList<>();
    private static final List<float[]> GLOW = new ArrayList<>();
    private static final List<float[]> DARK = new ArrayList<>();
    private static Vec3 cam;
    private static Vec3 feet;
    private static Vec3 fwd;
    private static Vec3 left;

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SWEEPS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            SWEEPS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        cam = event.getCamera().m_90583_();
        BODY.clear();
        GLOW.clear();
        DARK.clear();
        for (Iterator<Sweep> it = SWEEPS.values().iterator(); it.hasNext(); ) {
            Sweep s = it.next();
            float age = EffectTime.age((double) s.start, now);
            Entity owner = mc.f_91073_.m_6815_(s.owner);
            Entity target = mc.f_91073_.m_6815_(s.target);
            if (age > KuramaSweep.FX_LIFE || age < -20.0F || owner == null || target == null) {
                it.remove();
                continue;
            }
            feet = owner.m_20318_(partial);
            Vec3 tpos = target.m_20318_(partial);
            Vec3 chest = tpos.m_82520_(0.0D, target.m_20206_() * 0.6D, 0.0D);
            Vec3 flat = new Vec3(tpos.f_82479_ - feet.f_82479_, 0.0D, tpos.f_82481_ - feet.f_82481_);
            fwd = flat.m_82556_() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.m_82541_();
            left = new Vec3(fwd.f_82481_, 0.0D, -fwd.f_82479_);
            double dist = Math.max(1.5D, flat.m_82553_());
            draw(age, chest, dist);
        }
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        flush(buffers, RenderType.m_269166_(), m, BODY);
        flush(buffers, RenderType.m_110502_(), m, GLOW);
        flush(buffers, RenderType.m_269166_(), m, DARK);
    }

    private static void flush(MultiBufferSource.BufferSource buffers, RenderType type, Matrix4f m, List<float[]> quads) {
        if (quads.isEmpty()) {
            return;
        }
        VertexConsumer out = buffers.m_6299_(type);
        for (float[] q : quads) {
            // 4 corners x (x y z r g b a), both windings.
            int[] order = {0, 1, 2, 3, 3, 2, 1, 0};
            for (int o : order) {
                int b = o * 7;
                out.m_252986_(m, q[b], q[b + 1], q[b + 2]).m_85950_(q[b + 3], q[b + 4], q[b + 5], q[b + 6]).m_5752_();
            }
        }
        buffers.m_109912_(type);
    }

    /** Local (left, up, toward target) -> world. */
    private static Vec3 w(double x, double y, double z) {
        return feet.m_82549_(left.m_82490_(x)).m_82520_(0.0D, y, 0.0D).m_82549_(fwd.m_82490_(z));
    }

    private static Vec3 w(Vec3 l) {
        return w(l.f_82479_, l.f_82480_, l.f_82481_);
    }

    private static Vec3 bez(Vec3[] p, double k) {
        Vec3[] q = p.clone();
        for (int n = q.length - 1; n > 0; n--) {
            for (int i = 0; i < n; i++) {
                q[i] = q[i].m_82490_(1.0D - k).m_82549_(q[i + 1].m_82490_(k));
            }
        }
        return q[0];
    }

    private static void draw(float age, Vec3 chest, double dist) {
        double zs = dist / 3.2D;
        // Windup: the tails fan out, then fade as the sweep starts.
        if (age < KuramaSweep.WINDUP + 3) {
            float g = 0.6F + 0.4F * Math.min(1.0F, age / KuramaSweep.WINDUP);
            float fade = age < KuramaSweep.WINDUP ? 1.0F : 1.0F - (age - KuramaSweep.WINDUP) / 3.0F;
            for (int k = 0; k < 9; k++) {
                double a = -1.2D + k * 0.3D + 0.06D * Math.sin(age * 0.8D + k);
                Vec3[] c = {TAIL_ROOT, new Vec3(Math.sin(a) * 1.0D * g, 1.2D + 0.4D * g, -0.9D * g),
                        new Vec3(Math.sin(a) * 2.0D * g, 1.6D + 1.6D * g * Math.cos(a), -1.6D * g)};
                Vec3[] path = new Vec3[13];
                float[] width = new float[13];
                for (int i = 0; i < 13; i++) {
                    path[i] = w(bez(c, i / 12.0D));
                    width[i] = 0.32F * (1.0F - i / 13.0F) + 0.05F;
                }
                flame(path, width, 0.85F * fade);
            }
        }
        // The sweep: tips ride the arc, bodies rooted at the lower back, two fading ghosts behind.
        if (age >= KuramaSweep.WINDUP && age <= KuramaSweep.SWEEP_END + 3) {
            Vec3[] arc = {new Vec3(3.4D, 0.5D, -0.8D), new Vec3(5.2D, 0.4D, 2.8D * zs), new Vec3(1.0D, 0.8D, dist),
                    new Vec3(-1.8D, 2.8D, dist + 0.4D), new Vec3(-2.0D, 4.6D, dist)};
            double head = Math.pow(Math.min(1.0D, (age - KuramaSweep.WINDUP) / (double) (KuramaSweep.SWEEP_END - KuramaSweep.WINDUP)), 1.6D);
            float after = age <= KuramaSweep.SWEEP_END ? 1.0F : 1.0F - (age - KuramaSweep.SWEEP_END) / 3.0F;
            double[] ghosts = {0.18D, 0.09D, 0.0D};
            double[] offs = {-0.5D, -0.17D, 0.17D, 0.5D};
            int n = 20;
            for (double ghost : ghosts) {
                double hk = Math.max(0.0D, head - ghost);
                for (int j = 0; j < offs.length; j++) {
                    double off = offs[j];
                    Vec3[] cj = new Vec3[arc.length];
                    for (int i = 0; i < arc.length; i++) {
                        Vec3 q = arc[i];
                        cj[i] = new Vec3(q.f_82479_, q.f_82480_ + off * (1.0D + q.f_82480_ * 0.3D), q.f_82481_ + off * 0.6D);
                    }
                    Vec3 tip = bez(cj, hk);
                    Vec3 back = bez(cj, Math.max(0.0D, hk - 0.25D));
                    Vec3 mid = TAIL_ROOT.m_82490_(0.35D).m_82549_(tip.m_82490_(0.35D)).m_82549_(back.m_82490_(0.3D)).m_82520_(0.0D, 0.6D, -0.4D);
                    Vec3[] c = {TAIL_ROOT, mid, tip};
                    Vec3[] path = new Vec3[n + 1];
                    float[] width = new float[n + 1];
                    for (int i = 0; i <= n; i++) {
                        path[i] = w(bez(c, i / (double) n));
                        width[i] = (float) (0.6D * Math.pow(1.0D - i / (double) (n + 1), 0.7D) + 0.05D);
                    }
                    float fade = (float) ((1.0D - ghost * 3.5D) * (0.8D + 0.2D * (j % 2))) * after;
                    flame(path, width, fade);
                }
            }
        }
        claw(age, KuramaSweep.CLAW1, chest, false);
        claw(age, KuramaSweep.CLAW2, chest, true);
    }

    private static void claw(float age, int at, Vec3 chest, boolean flip) {
        float t = age - at;
        if (t < 0.0F || t > 9.0F) {
            return;
        }
        Vec3 shoulder = w(SHOULDER);
        Vec3 d = chest.m_82546_(shoulder);
        double len = d.m_82553_();
        if (len < 0.5D) {
            return;
        }
        Vec3 dir = d.m_82490_(1.0D / len);
        int reach = KuramaSweep.CLAW_REACH;
        // The arm: out over `reach` ticks, holds a tick, snaps back.
        float out = t <= reach ? t / reach : t <= reach + 1 ? 1.0F : Math.max(0.0F, 1.0F - (t - reach - 1) / 2.0F);
        if (out > 0.02F) {
            Vec3 hand = shoulder.m_82549_(d.m_82490_(out));
            int n = 12;
            Vec3[] path = new Vec3[n + 1];
            float[] width = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                path[i] = shoulder.m_82549_(hand.m_82546_(shoulder).m_82490_(i / (double) n));
                width[i] = 0.5F + 0.1F * (float) Math.sin(i * 1.3D + age);
            }
            flame(path, width, 1.0F);
            if (t <= reach + 1) {
                openHand(hand, dir);
            }
        }
        // The rake: a spotted chakra smear over them.
        if (t >= reach && t <= reach + 1.5F) {
            float k = (t - reach) / 1.5F;
            smear(chest, 1.2F * (1.0F - 0.3F * k), 1.0F - k * 0.5F, flip);
        }
        // What it leaves: 4 claw marks across them, fading.
        if (t >= reach + 1 && t <= reach + 6.5F) {
            float k = (t - reach - 1) / 5.5F;
            marks(chest, k, flip);
        }
    }

    // ---- shapes ----------------------------------------------------------------------------------

    /** A flaming chakra limb: soft orange body, then additive orange flame, yellow body, white core. */
    private static void flame(Vec3[] path, float[] width, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        ribbon(BODY, path, width, 0.95F, 1.0F, 0.5F, 0.1F, 0.3F * alpha);
        ribbon(GLOW, path, width, 1.3F, 1.0F, 0.45F, 0.08F, 0.5F * alpha);
        ribbon(GLOW, path, width, 0.8F, 1.0F, 0.78F, 0.2F, 0.75F * alpha);
        ribbon(GLOW, path, width, 0.3F, 1.0F, 0.98F, 0.86F, 0.9F * alpha);
    }

    private static void openHand(Vec3 hand, Vec3 dir) {
        Vec3 side = dir.m_82537_(new Vec3(0.0D, 1.0D, 0.0D));
        side = side.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : side.m_82541_();
        Vec3 up = side.m_82537_(dir).m_82541_();
        disc(GLOW, hand, 0.42F, 1.0F, 0.85F, 0.45F, 0.9F);
        double[] angles = {-60.0D, -20.0D, 20.0D, 60.0D, 160.0D};
        for (int i = 0; i < angles.length; i++) {
            double a = Math.toRadians(angles[i]);
            double l = i == 4 ? 0.45D : 0.75D;
            Vec3 spread = side.m_82490_(Math.cos(a)).m_82549_(up.m_82490_(Math.sin(a)));
            Vec3 knuckle = hand.m_82549_(spread.m_82490_(0.3D));
            Vec3 tip = knuckle.m_82549_(dir.m_82490_(l)).m_82549_(spread.m_82490_(0.2D));
            Vec3 claw = tip.m_82549_(dir.m_82490_(0.25D)).m_82546_(spread.m_82490_(0.08D));
            Vec3[] path = {knuckle, tip, claw};
            float[] width = {0.17F, 0.14F, 0.04F};
            ribbon(GLOW, path, width, 1.0F, 1.0F, 0.95F, 0.75F, 0.95F);
            ribbon(GLOW, path, width, 1.6F, 1.0F, 0.7F, 0.2F, 0.45F);
        }
    }

    /** The rake: a big yellow chakra blob squashed along the rake, dark Kurama spots on it. */
    private static void smear(Vec3 c, float r, float alpha, boolean flip) {
        Random rnd = new Random(flip ? 11 : 7);
        disc(BODY, c, r * 1.1F, 1.0F, 0.75F, 0.15F, 0.45F * alpha);
        disc(GLOW, c, r, 1.0F, 0.82F, 0.2F, 0.85F * alpha);
        disc(GLOW, c, r * 0.45F, 1.0F, 1.0F, 0.85F, 0.9F * alpha);
        Vec3 view = c.m_82546_(cam).m_82541_();
        Vec3 u = view.m_82537_(new Vec3(0.0D, 1.0D, 0.0D));
        u = u.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : u.m_82541_();
        Vec3 v = u.m_82537_(view).m_82541_();
        for (int i = 0; i < 7; i++) {
            Vec3 at = c.m_82549_(u.m_82490_((rnd.nextDouble() - 0.5D) * r * 1.6D)).m_82549_(v.m_82490_((rnd.nextDouble() - 0.5D) * r * 1.1D))
                    .m_82546_(view.m_82490_(0.05D));
            disc(DARK, at, (float) (r * (0.1D + rnd.nextDouble() * 0.12D)), 0.25F, 0.08F, 0.0F, 0.8F * alpha);
        }
    }

    /** 4 parallel claw marks across them (in the plane facing you), orange with a dark core, tapered. */
    private static void marks(Vec3 c, float k, boolean flip) {
        float alpha = 1.0F - k;
        Vec3 a = left.m_82490_(flip ? 1.3D : -1.3D).m_82520_(0.0D, -0.9D, 0.0D).m_82549_(fwd.m_82490_(-0.3D));
        int n = 10;
        for (int j = 0; j < 4; j++) {
            double o = (j - 1.5D) * 0.36D;
            Vec3 p0 = c.m_82549_(a).m_82520_(0.0D, o, 0.0D);
            Vec3 p1 = c.m_82546_(a).m_82520_(0.0D, o, 0.0D);
            Vec3[] path = new Vec3[n + 1];
            float[] width = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                path[i] = p0.m_82549_(p1.m_82546_(p0).m_82490_(i / (double) n));
                width[i] = (float) (0.3D * Math.sin(Math.PI * i / n)) + 0.01F;
            }
            ribbon(BODY, path, width, 1.6F, 1.0F, 0.55F, 0.1F, 0.55F * alpha);
            ribbon(GLOW, path, width, 1.0F, 1.0F, 0.82F, 0.25F, 0.85F * alpha);
            ribbon(DARK, path, width, 0.45F, 0.2F, 0.05F, 0.0F, 0.85F * alpha);
        }
    }

    /** Camera-facing strip along path: full alpha down the middle, 0 at the edges. */
    private static void ribbon(List<float[]> pass, Vec3[] path, float[] width, float scale, float r, float g, float b, float a) {
        int n = path.length;
        Vec3[] side = new Vec3[n];
        for (int i = 0; i < n; i++) {
            Vec3 tan = path[Math.min(n - 1, i + 1)].m_82546_(path[Math.max(0, i - 1)]);
            Vec3 view = path[i].m_82546_(cam);
            Vec3 s = tan.m_82537_(view);
            side[i] = s.m_82556_() < 1.0E-8D ? Vec3.f_82478_ : s.m_82541_().m_82490_(width[i] * scale * 0.5D);
        }
        for (int i = 0; i + 1 < n; i++) {
            if (path[i].m_82554_(cam) < CAMERA_SKIP || path[i + 1].m_82554_(cam) < CAMERA_SKIP) {
                continue;
            }
            Vec3 p0 = path[i];
            Vec3 p1 = path[i + 1];
            quad(pass, p0.m_82546_(side[i]), 0.0F, p1.m_82546_(side[i + 1]), 0.0F, p1, a, p0, a, r, g, b);
            quad(pass, p0, a, p1, a, p1.m_82549_(side[i + 1]), 0.0F, p0.m_82549_(side[i]), 0.0F, r, g, b);
        }
    }

    /** Camera-facing disc (triangle fan as degenerate quads), solid in the middle, soft rim. */
    private static void disc(List<float[]> pass, Vec3 c, float radius, float r, float g, float b, float a) {
        if (c.m_82554_(cam) < CAMERA_SKIP + radius) {
            return;
        }
        Vec3 view = c.m_82546_(cam).m_82541_();
        Vec3 u = view.m_82537_(new Vec3(0.0D, 1.0D, 0.0D));
        u = u.m_82556_() < 1.0E-4D ? new Vec3(1.0D, 0.0D, 0.0D) : u.m_82541_();
        Vec3 v = u.m_82537_(view).m_82541_();
        int seg = 14;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2.0D / seg;
            double a1 = (i + 1) * Math.PI * 2.0D / seg;
            // Lumpy rim (chakra, not a coin).
            double r0 = radius * (0.85D + 0.15D * Math.sin(a0 * 3.0D));
            double r1 = radius * (0.85D + 0.15D * Math.sin(a1 * 3.0D));
            Vec3 p0 = c.m_82549_(u.m_82490_(Math.cos(a0) * r0 * 1.3D)).m_82549_(v.m_82490_(Math.sin(a0) * r0 * 0.8D));
            Vec3 p1 = c.m_82549_(u.m_82490_(Math.cos(a1) * r1 * 1.3D)).m_82549_(v.m_82490_(Math.sin(a1) * r1 * 0.8D));
            quad(pass, c, a, p0, a * 0.6F, p1, a * 0.6F, p1, a * 0.6F, r, g, b);
        }
    }

    private static void quad(List<float[]> pass, Vec3 p0, float a0, Vec3 p1, float a1, Vec3 p2, float a2, Vec3 p3, float a3,
                             float r, float g, float b) {
        float[] q = new float[28];
        Vec3[] p = {p0, p1, p2, p3};
        float[] al = {a0, a1, a2, a3};
        for (int i = 0; i < 4; i++) {
            q[i * 7] = (float) (p[i].f_82479_ - cam.f_82479_);
            q[i * 7 + 1] = (float) (p[i].f_82480_ - cam.f_82480_);
            q[i * 7 + 2] = (float) (p[i].f_82481_ - cam.f_82481_);
            q[i * 7 + 3] = r;
            q[i * 7 + 4] = g;
            q[i * 7 + 5] = b;
            q[i * 7 + 6] = al[i];
        }
        pass.add(q);
    }
}
