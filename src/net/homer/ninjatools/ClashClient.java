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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Drawn melee clash effects (NinjaNet.ClashFx), replacing the vanilla particles of the four melee clashes:
 * - PUNCH: two punches at once: white core, impact lines bursting across the plane between them, one shock ring, sparks
 * - DASH: chakra dashes meeting: held for the hit-stop: crackling impact lines re-drawn every 2 ticks, a pulsing core,
 *   a shock ring every 4 ticks, a dust ring on the ground, sparks pouring out
 * - KICK: kick clash: the same held pressure, slower and lower (at the shins), ground dust every 10 ticks
 * - BARRAGE: barrage clash: small impact stars popping all over the space between the fists, every tick
 * - BURST: the end of a held clash (or the winner breaking through): big ring, long impact lines, sparks, bias = the
 *   way the loser flies (0 = both apart)
 * - STOP: removes held effects near the spot (a clash cut short)
 * Additive (RenderType.lightning) for the light, translucent debugQuads for the dust and the ring body. Every quad is
 * sent in both windings so nothing is culled from behind.
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_252986_ vertex, m_85950_ color, m_5752_ endVertex,
 * m_90583_ getPosition, m_46467_ getGameTime, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer,
 * m_109912_ endBatch.
 */
final class ClashClient {
    static final int PUNCH = 0;
    static final int DASH = 1;
    static final int KICK = 2;
    static final int BARRAGE = 3;
    static final int BURST = 4;
    static final int STOP = 5;
    /** Melee hits (NinjaCombat.hitFx): small, thin, quick (they chain), drawn facing the camera; no flash on light ones. */
    static final int HIT_LIGHT = 6;
    static final int HIT_MED = 7;
    static final int HIT_HEAVY = 8;
    /** A dust ring rolling out over the ground (replaces the old cloud-particle rings). */
    static final int DUST = 9;
    /** Barrage afterimage fist: a short white streak shooting forward to the spot, a tiny pop at its tip. */
    static final int PUNCH_STREAK = 10;
    /**
     * Rasengan vs black Chidori (JutsuClash): the black sphere of the original Valley of the End (user reference
     * 2026-11-06): a dark grey matte sphere swallowing both, a white-hot heart, white stepped "circuit" lines crackling
     * round it; then it bursts. bias = radius.
     */
    static final int BLACK_SPHERE = 11;
    private static final float SPHERE_GROW = 5.0F;
    private static final float SPHERE_BURST = 12.0F;

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/clash");
    private static final String[] NAMES = {"punch", "dash", "kick", "barrage", "burst", "stop", "light hit", "hit", "heavy hit", "dust", "punch streak", "black sphere"};

    private record Fx(int kind, Vec3 at, Vector3f axis, int life, float ground, float bias, long start, long seed) {
    }

    private static final List<Fx> FX = new ArrayList<>();
    private static int HIT_LOGS;

    private ClashClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, ClashClient::onRender);
    }

    static void add(int kind, double x, double y, double z, float ax, float az, int life, float ground, float bias) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        Vec3 at = new Vec3(x, y, z);
        if (kind == STOP) {
            FX.removeIf(f -> f.kind != BURST && f.kind != PUNCH && f.at.m_82554_(at) < 3.0D);
            return;
        }
        if (FX.size() >= 48) {
            return;
        }
        boolean hit = kind >= HIT_LIGHT && kind != BLACK_SPHERE;
        if (hit && FX.size() >= 40) {
            return;
        }
        Vector3f axis = new Vector3f(ax, 0.0F, az);
        if (axis.lengthSquared() < 1.0E-6F) {
            axis.set(1.0F, 0.0F, 0.0F);
        }
        axis.normalize();
        FX.add(new Fx(kind, at, axis, Math.max(1, life), ground, bias, mc.f_91073_.m_46467_(), System.nanoTime() ^ (long) (x * 31.0D + z * 17.0D)));
        if (!hit || HIT_LOGS++ % 20 == 0) LOG.info("{} drawn at {} {} {} for {} ticks", NAMES[Math.min(kind, NAMES.length - 1)],
                String.format("%.1f", x), String.format("%.1f", y), String.format("%.1f", z), life);
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FX.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FX.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        FX.removeIf(f -> {
            float age = EffectTime.age(f.start, now, partial);
            return age > f.life + tail(f) || age < -40.0F;
        });
        if (FX.isEmpty()) {
            return;
        }
        // Dust and ring bodies first (translucent), then the light on top (additive).
        VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
        for (Fx f : FX) {
            drawDark(dark, m, f, EffectTime.age(f.start, now, partial), cam);
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Fx f : FX) {
            drawGlow(glow, m, f, EffectTime.age(f.start, now, partial), cam);
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    /** Ticks a held effect keeps fading after its life. */
    private static int tail(Fx f) {
        return f.kind == DASH || f.kind == KICK || f.kind == BARRAGE ? 4 : 0;
    }

    // ---- per kind ---------------------------------------------------------------------------------------------

    private static void drawDark(VertexConsumer out, Matrix4f m, Fx f, float age, Vec3 cam) {
        Vector3f c = rel(f.at, cam);
        Vector3f side = new Vector3f(-f.axis.z, 0.0F, f.axis.x);
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        float fade = holdFade(f, age);
        switch (f.kind) {
            case PUNCH -> {
                float k = age / f.life;
                ringBody(out, m, c, side, up, 0.4F + 2.4F * ease(k), 0.18F * (1.0F - k), 0.35F * (1.0F - k));
            }
            case DASH -> {
                for (int i = 0; i < 3; i++) {
                    float ra = (age - i * 4.0F) % 12.0F;
                    if (ra >= 0.0F && age - i * 4.0F >= 0.0F) {
                        float k = ra / 12.0F;
                        ringBody(out, m, c, side, up, 0.5F + 3.2F * ease(k), 0.22F * (1.0F - k), 0.3F * (1.0F - k) * fade);
                    }
                }
                groundDust(out, m, f, cam, age % 14.0F / 14.0F, 3.8F, fade);
            }
            case KICK -> {
                for (int i = 0; i < 2; i++) {
                    float ra = (age - i * 6.0F) % 12.0F;
                    if (ra >= 0.0F && age - i * 6.0F >= 0.0F) {
                        float k = ra / 12.0F;
                        ringBody(out, m, c, side, up, 0.4F + 2.2F * ease(k), 0.16F * (1.0F - k), 0.25F * (1.0F - k) * fade);
                    }
                }
                groundDust(out, m, f, cam, age % 10.0F / 10.0F, 2.6F, fade);
            }
            case BARRAGE -> groundDust(out, m, f, cam, age % 8.0F / 8.0F, 2.2F, fade * 0.8F);
            case BURST -> {
                float k = age / f.life;
                ringBody(out, m, c, side, up, 0.6F + 5.0F * ease(k), 0.35F * (1.0F - k), 0.4F * (1.0F - k));
                groundDust(out, m, f, cam, k, 5.0F, 1.0F);
            }
            case HIT_HEAVY -> {
                float k = age / f.life;
                Vector3f[] b = facing(c);
                ringBody(out, m, c, b[0], b[1], 0.3F + 1.6F * ease(k), 0.12F * (1.0F - k), 0.3F * (1.0F - k));
            }
            case DUST -> groundDust(out, m, f, cam, age / f.life, 2.4F, 1.0F);
            case BLACK_SPHERE -> sphereShell(out, m, f, c, age);
            default -> {
            }
        }
    }

    /** Right and up of the plane facing the camera at c (the camera is the origin). */
    private static Vector3f[] facing(Vector3f c) {
        Vector3f view = new Vector3f(c);
        if (view.lengthSquared() < 1.0E-4F) {
            view.set(0.0F, 0.0F, 1.0F);
        }
        view.normalize();
        Vector3f right = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize();
        return new Vector3f[] {right, new Vector3f(right).cross(view).normalize()};
    }

    /** A melee hit: impact lines facing the camera, the way the hit went (if known) a few streaks punch through. */
    private static void hit(VertexConsumer out, Matrix4f m, Fx f, Vector3f c, float age, int lines, float len, float width,
                            float core, float ring, int sparks) {
        float k = age / f.life;
        Vector3f[] b = facing(c);
        Random r = new Random(f.seed);
        if (core > 0.0F && age < 3.0F) {
            core(out, m, c, core * (1.0F + age * 0.3F), 1.0F - age / 3.0F);
        }
        spikes(out, m, c, b[0], b[1], r, lines, len * 0.15F, len, width, k, 0.0F);
        if (ring > 0.0F) {
            ringEdge(out, m, c, b[0], b[1], 0.2F + ring * ease(k), 0.025F, 0.75F * (1.0F - k));
        }
        if (f.bias > 0.5F) {
            // Streaks shooting out the far side, along the hit.
            for (int i = 0; i < 3; i++) {
                float off1 = (r.nextFloat() - 0.5F) * 0.5F;
                float off2 = (r.nextFloat() - 0.5F) * 0.5F;
                Vector3f o = new Vector3f(b[0]).mul(off1).add(new Vector3f(b[1]).mul(off2));
                float head = 0.2F + len * 1.3F * ease(Math.min(1.0F, k * 2.0F));
                float tailL = Math.max(0.0F, head - len * (1.0F - k));
                Vector3f a0 = new Vector3f(c).add(o).add(new Vector3f(f.axis).mul(tailL));
                Vector3f a1 = new Vector3f(c).add(o).add(new Vector3f(f.axis).mul(head));
                line(out, m, a0, a1, width * 0.6F, 1.0F, 1.0F, 1.0F, 0.9F * (1.0F - k));
            }
        }
        if (sparks > 0) {
            sparks(out, m, c, f.axis, b[0], new Random(f.seed + 7), sparks, age, f.bias > 0.5F ? 0.6F : 0.0F, 0.0F);
        }
    }

    /** The sphere's size now: snapping out over SPHERE_GROW ticks, swelling a little as it bursts. */
    private static float sphereR(Fx f, float age) {
        float r = f.bias * ease(Math.min(1.0F, age / SPHERE_GROW));
        float burst = age - (f.life - SPHERE_BURST);
        return burst > 0.0F ? r * (1.0F + 0.25F * burst / SPHERE_BURST) : r;
    }

    /** How solid the shell is: fading out while it bursts. */
    private static float sphereFade(Fx f, float age) {
        float burst = age - (f.life - SPHERE_BURST);
        return burst > 0.0F ? Math.max(0.0F, 1.0F - burst / (SPHERE_BURST * 0.6F)) : 1.0F;
    }

    /** The dark grey matte shell (translucent pass): a disc facing you, darker toward the rim, a soft edge. */
    private static void sphereShell(VertexConsumer out, Matrix4f m, Fx f, Vector3f c, float age) {
        float r = sphereR(f, age);
        float fade = sphereFade(f, age);
        if (r <= 0.01F || fade <= 0.01F) {
            return;
        }
        Vector3f[] b = facing(c);
        int rings = 10;
        int seg = 40;
        for (int i = 0; i < rings; i++) {
            float k0 = i / (float) rings;
            float k1 = (i + 1) / (float) rings;
            float g0 = 0.36F - 0.1F * k0;
            float g1 = 0.36F - 0.1F * k1;
            float a0 = 0.93F * fade;
            float a1 = (i == rings - 1 ? 0.0F : 0.93F) * fade;
            for (int sg = 0; sg < seg; sg++) {
                double t0 = sg * Math.PI * 2.0D / seg;
                double t1 = (sg + 1) * Math.PI * 2.0D / seg;
                Vector3f p00 = at(c, dir(b[0], b[1], t0), r * k0);
                Vector3f p01 = at(c, dir(b[0], b[1], t1), r * k0);
                Vector3f p10 = at(c, dir(b[0], b[1], t0), r * k1);
                Vector3f p11 = at(c, dir(b[0], b[1], t1), r * k1);
                quadC(out, m, p00, p01, p11, p10, g0, g0 * 0.97F, g0 * 1.03F, a0, g1, a1);
            }
        }
    }

    /** The white-hot heart and the circuit lines (additive pass), and the burst. */
    private static void sphereLight(VertexConsumer out, Matrix4f m, Fx f, Vector3f c, float age) {
        float r = sphereR(f, age);
        float fade = sphereFade(f, age);
        if (r <= 0.01F) {
            return;
        }
        Vector3f[] b = facing(c);
        float pulse = 0.9F + 0.1F * (float) Math.sin(age * 1.3F);
        // The heart: white, faintly pink and green at its edge like the reference.
        core(out, m, c, r * 0.32F * pulse, Math.max(fade, 0.6F));
        ringBand(out, m, c, b, 0.0F, r * 0.62F * pulse, 1.0F, 0.92F, 1.0F, 0.55F * fade, 0.0F);
        ringBand(out, m, c, b, r * 0.4F, r * 0.66F, 0.85F, 1.0F, 0.9F, 0.0F, 0.0F);
        // Circuit lines: short steps along the screen's right/up, crackling (re-cut every 2 ticks, half of them).
        int flick = (int) (age / 2.0F);
        for (int pass = 0; pass < 2; pass++) {
            Random rnd = new Random(f.seed + (pass == 0 ? 0 : flick * 7919L));
            for (int i = 0; i < 36; i++) {
                double a = rnd.nextDouble() * Math.PI * 2.0D;
                float rr = r * (0.48F + rnd.nextFloat() * 0.38F);
                float x = (float) Math.cos(a) * rr;
                float y = (float) Math.sin(a) * rr;
                int steps = 2 + rnd.nextInt(4);
                for (int st = 0; st < steps; st++) {
                    float len = r * (0.03F + rnd.nextFloat() * 0.07F) * (rnd.nextBoolean() ? 1.0F : -1.0F);
                    float nx = x;
                    float ny = y;
                    if (rnd.nextBoolean()) {
                        nx += len;
                    } else {
                        ny += len;
                    }
                    if (nx * nx + ny * ny > r * r * 0.85F) {
                        break;
                    }
                    Vector3f p0 = new Vector3f(c).add(new Vector3f(b[0]).mul(x)).add(new Vector3f(b[1]).mul(y));
                    Vector3f p1 = new Vector3f(c).add(new Vector3f(b[0]).mul(nx)).add(new Vector3f(b[1]).mul(ny));
                    line(out, m, p0, p1, r * 0.007F, 0.93F, 0.93F, 1.0F, 0.95F * fade);
                    x = nx;
                    y = ny;
                }
            }
        }
        // The burst: a white ring racing out, the heart flaring.
        float burst = age - (f.life - SPHERE_BURST);
        if (burst > 0.0F) {
            float k = burst / SPHERE_BURST;
            core(out, m, c, r * (0.4F + 0.6F * k), 1.0F - k);
            ringEdge(out, m, c, b[0], b[1], r * (1.0F + 2.5F * ease(k)), r * 0.03F, 0.9F * (1.0F - k));
        }
    }

    /** A flat band in plane b from r0 to r1, alpha a0 at r0 to a1 at r1. */
    private static void ringBand(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f[] b, float r0, float r1, float cr, float cg, float cb,
                                 float a0, float a1) {
        if (a0 <= 0.01F && a1 <= 0.01F) {
            return;
        }
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            Vector3f d0 = dir(b[0], b[1], i * Math.PI * 2.0D / seg);
            Vector3f d1 = dir(b[0], b[1], (i + 1) * Math.PI * 2.0D / seg);
            quad(out, m, at(c, d0, r0), at(c, d1, r0), at(c, d1, r1), at(c, d0, r1), cr, cg, cb, a0, a0, a1, a1);
        }
    }

    /** A quad shaded from grey g0 (p0, p1) to g1 (p2, p3). */
    private static void quadC(VertexConsumer out, Matrix4f m, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float r, float g, float bl,
                              float a0, float g1, float a1) {
        v(out, m, p0, r, g, bl, a0);
        v(out, m, p1, r, g, bl, a0);
        v(out, m, p2, g1, g1 * 0.97F, g1 * 1.03F, a1);
        v(out, m, p3, g1, g1 * 0.97F, g1 * 1.03F, a1);
        v(out, m, p3, g1, g1 * 0.97F, g1 * 1.03F, a1);
        v(out, m, p2, g1, g1 * 0.97F, g1 * 1.03F, a1);
        v(out, m, p1, r, g, bl, a0);
        v(out, m, p0, r, g, bl, a0);
    }

    /** c = the fist's end; the streak trails back along the axis, sliding forward and thinning out. */
    private static void punchStreak(VertexConsumer out, Matrix4f m, Fx f, Vector3f c, float age) {
        float k = age / f.life;
        Random r = new Random(f.seed);
        float len = 0.7F + r.nextFloat() * 0.4F;
        float push = 0.25F * ease(k);
        Vector3f tip = new Vector3f(c).add(new Vector3f(f.axis).mul(push));
        Vector3f back = new Vector3f(tip).sub(new Vector3f(f.axis).mul(len * (1.0F - 0.6F * k)));
        float a = 1.0F - k;
        line(out, m, back, tip, 0.05F * (1.0F - 0.5F * k), 1.0F, 1.0F, 1.0F, 0.85F * a);
        // Two thinner side streaks, a little behind.
        Vector3f[] b = facing(c);
        for (int i = -1; i <= 1; i += 2) {
            Vector3f o = new Vector3f(b[1]).mul(0.09F * i).add(new Vector3f(b[0]).mul(0.05F * i));
            line(out, m, new Vector3f(back).add(o).sub(new Vector3f(f.axis).mul(0.15F)), new Vector3f(tip).add(o).sub(new Vector3f(f.axis).mul(0.2F)),
                    0.022F, 0.75F, 0.9F, 1.0F, 0.6F * a);
        }
        if (age < 2.0F) {
            spikes(out, m, tip, b[0], b[1], r, 4, 0.05F, 0.3F, 0.025F, age / 2.0F, 0.0F);
        }
    }

    private static void drawGlow(VertexConsumer out, Matrix4f m, Fx f, float age, Vec3 cam) {
        Vector3f c = rel(f.at, cam);
        Vector3f side = new Vector3f(-f.axis.z, 0.0F, f.axis.x);
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        float fade = holdFade(f, age);
        switch (f.kind) {
            case PUNCH -> {
                float k = age / f.life;
                if (age < 4.0F) {
                    core(out, m, c, 0.35F + age * 0.12F, 1.0F - age / 4.0F);
                }
                spikes(out, m, c, side, up, new Random(f.seed), 10, 0.25F, 1.9F, 0.07F, k, 0.0F);
                ringEdge(out, m, c, side, up, 0.4F + 2.4F * ease(k), 0.03F, 0.8F * (1.0F - k));
                sparks(out, m, c, f.axis, side, new Random(f.seed + 7), 12, age, 0.0F, 0.0F);
            }
            case DASH -> {
                float pulse = 0.75F + 0.25F * (float) Math.sin(age * 1.9F);
                core(out, m, c, (0.45F + 0.1F * pulse) * Math.min(1.0F, age / 2.0F + 0.4F), fade);
                int flick = (int) (age / 2.0F);
                float ka = (age % 2.0F) / 2.0F;
                spikes(out, m, c, side, up, new Random(f.seed + flick * 101L), 12, 0.3F, 2.6F, 0.08F, ka * 0.6F, 1.0F - fade);
                for (int i = 0; i < 3; i++) {
                    float ra = (age - i * 4.0F) % 12.0F;
                    if (ra >= 0.0F && age - i * 4.0F >= 0.0F) {
                        float k = ra / 12.0F;
                        ringEdge(out, m, c, side, up, 0.5F + 3.2F * ease(k), 0.035F, 0.7F * (1.0F - k) * fade);
                    }
                }
                streamSparks(out, m, c, f, side, age, 3, fade);
            }
            case KICK -> {
                float pulse = 0.75F + 0.25F * (float) Math.sin(age * 1.2F);
                core(out, m, c, 0.3F + 0.08F * pulse, fade * 0.8F);
                int flick = (int) (age / 3.0F);
                float ka = (age % 3.0F) / 3.0F;
                spikes(out, m, c, side, up, new Random(f.seed + flick * 101L), 8, 0.25F, 1.7F, 0.06F, ka * 0.6F, 1.0F - fade);
                for (int i = 0; i < 2; i++) {
                    float ra = (age - i * 6.0F) % 12.0F;
                    if (ra >= 0.0F && age - i * 6.0F >= 0.0F) {
                        float k = ra / 12.0F;
                        ringEdge(out, m, c, side, up, 0.4F + 2.2F * ease(k), 0.03F, 0.6F * (1.0F - k) * fade);
                    }
                }
                streamSparks(out, m, c, f, side, age, 2, fade);
            }
            case BARRAGE -> {
                core(out, m, c, 0.22F, fade * 0.6F);
                // A new small star every tick, each living 4 ticks, scattered over the space between the fists.
                int nowTick = (int) age;
                for (int j = nowTick - 4; j <= nowTick; j++) {
                    if (j < 0 || j > f.life) {
                        continue;
                    }
                    Random r = new Random(f.seed + j * 7919L);
                    for (int s = 0; s < 2; s++) {
                        float sx = (r.nextFloat() - 0.5F) * 1.4F;
                        float sy = (r.nextFloat() - 0.5F) * 1.0F;
                        float sa = (r.nextFloat() - 0.5F) * 0.5F;
                        Vector3f at = new Vector3f(c).add(new Vector3f(side).mul(sx)).add(0.0F, sy, 0.0F).add(new Vector3f(f.axis).mul(sa));
                        float k = (age - j) / 4.0F;
                        if (k < 0.0F || k > 1.0F) {
                            continue;
                        }
                        if (k < 0.4F) {
                            core(out, m, at, 0.12F + k * 0.2F, (1.0F - k / 0.4F) * fade);
                        }
                        spikes(out, m, at, side, up, r, 6, 0.08F, 0.55F, 0.035F, k, 0.0F);
                    }
                }
            }
            case BURST -> {
                float k = age / f.life;
                if (age < 5.0F) {
                    core(out, m, c, 0.6F + age * 0.25F, 1.0F - age / 5.0F);
                }
                spikes(out, m, c, side, up, new Random(f.seed), 16, 0.4F, 3.8F, 0.11F, k, 0.0F);
                ringEdge(out, m, c, side, up, 0.6F + 5.0F * ease(k), 0.05F, 0.9F * (1.0F - k));
                ringEdge(out, m, c, side, up, 0.3F + 3.0F * ease(k), 0.03F, 0.6F * (1.0F - k));
                sparks(out, m, c, f.axis, side, new Random(f.seed + 7), 22, age, f.bias, 0.0F);
            }
            case PUNCH_STREAK -> punchStreak(out, m, f, c, age);
            case BLACK_SPHERE -> sphereLight(out, m, f, c, age);
            case HIT_LIGHT -> hit(out, m, f, c, age, 5, 0.6F, 0.03F, 0.0F, 0.0F, 0);
            case HIT_MED -> hit(out, m, f, c, age, 7, 0.95F, 0.04F, 0.12F, 0.8F, 5);
            case HIT_HEAVY -> hit(out, m, f, c, age, 10, 1.5F, 0.055F, 0.25F, 1.5F, 10);
            default -> {
            }
        }
    }

    /** Held effects: full, then out over the tail. */
    private static float holdFade(Fx f, float age) {
        if (tail(f) == 0) {
            return 1.0F;
        }
        return age <= f.life ? 1.0F : Math.max(0.0F, 1.0F - (age - f.life) / tail(f));
    }

    private static float ease(float k) {
        float q = 1.0F - Math.max(0.0F, Math.min(1.0F, k));
        return 1.0F - q * q * q;
    }

    // ---- shapes -----------------------------------------------------------------------------------------------

    /** Impact lines: tapered spikes shooting out across the plane (side, up), shooting out then thinning by k. */
    private static void spikes(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f side, Vector3f up, Random r,
                               int n, float inner, float outer, float width, float k, float dim) {
        float grow = Math.min(1.0F, k * 3.5F + 0.25F);
        float thin = 1.0F - Math.max(0.0F, k - 0.3F) / 0.7F;
        float alpha = (1.0F - dim) * Math.max(0.0F, thin);
        if (alpha <= 0.01F) {
            return;
        }
        for (int i = 0; i < n; i++) {
            double a = (i + r.nextFloat() * 0.8F) * Math.PI * 2.0D / n;
            float len = outer * (0.55F + r.nextFloat() * 0.6F) * grow;
            float r0 = inner * (0.6F + r.nextFloat() * 0.8F) + k * outer * 0.25F;
            float w = width * (0.6F + r.nextFloat() * 0.8F) * thin;
            Vector3f d = new Vector3f(side).mul((float) Math.cos(a)).add(new Vector3f(up).mul((float) Math.sin(a)));
            Vector3f e = new Vector3f(side).mul((float) -Math.sin(a)).add(new Vector3f(up).mul((float) Math.cos(a))).mul(w);
            Vector3f p0 = new Vector3f(c).add(new Vector3f(d).mul(r0));
            Vector3f p1 = new Vector3f(c).add(new Vector3f(d).mul(r0 + len));
            boolean blue = r.nextFloat() < 0.35F;
            float cr = blue ? 0.6F : 1.0F;
            float cg = blue ? 0.85F : 0.97F;
            float cb = 1.0F;
            quad(out, m, new Vector3f(p0).sub(e), new Vector3f(p0).add(e), p1, p1, cr, cg, cb, alpha, alpha, 0.0F, 0.0F);
        }
    }

    /** A white-hot ball facing the camera (the camera sits at the origin here). */
    private static void core(VertexConsumer out, Matrix4f m, Vector3f c, float radius, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        Vector3f view = new Vector3f(c);
        if (view.lengthSquared() < 1.0E-4F) {
            return;
        }
        view.normalize();
        Vector3f right = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize();
        Vector3f upv = new Vector3f(right).cross(view).normalize();
        int seg = 16;
        for (int layer = 0; layer < 2; layer++) {
            float rad = layer == 0 ? radius * 1.8F : radius;
            float ca = layer == 0 ? alpha * 0.35F : alpha;
            float g = layer == 0 ? 0.85F : 1.0F;
            for (int i = 0; i < seg; i++) {
                double a0 = i * Math.PI * 2.0D / seg;
                double a1 = (i + 1) * Math.PI * 2.0D / seg;
                Vector3f q0 = new Vector3f(c).add(new Vector3f(right).mul((float) Math.cos(a0) * rad)).add(new Vector3f(upv).mul((float) Math.sin(a0) * rad));
                Vector3f q1 = new Vector3f(c).add(new Vector3f(right).mul((float) Math.cos(a1) * rad)).add(new Vector3f(upv).mul((float) Math.sin(a1) * rad));
                quad(out, m, c, c, q1, q0, layer == 0 ? 0.7F : 1.0F, g, 1.0F, ca, ca, 0.0F, 0.0F);
            }
        }
    }

    /** Thin bright edge of a shock ring in the plane (side, up). */
    private static void ringEdge(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f side, Vector3f up, float r, float w, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            Vector3f d0 = dir(side, up, i * Math.PI * 2.0D / seg);
            Vector3f d1 = dir(side, up, (i + 1) * Math.PI * 2.0D / seg);
            quad(out, m, at(c, d0, r - w), at(c, d1, r - w), at(c, d1, r + w), at(c, d0, r + w), 0.85F, 0.95F, 1.0F, alpha, alpha, alpha, alpha);
        }
    }

    /** The soft pale body of a shock ring (translucent): fades in from the edge inward. */
    private static void ringBody(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f side, Vector3f up, float r, float w, float alpha) {
        if (alpha <= 0.01F || w <= 0.001F) {
            return;
        }
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            Vector3f d0 = dir(side, up, i * Math.PI * 2.0D / seg);
            Vector3f d1 = dir(side, up, (i + 1) * Math.PI * 2.0D / seg);
            quad(out, m, at(c, d0, Math.max(0.0F, r - w * 3.0F)), at(c, d1, Math.max(0.0F, r - w * 3.0F)), at(c, d1, r), at(c, d0, r),
                    0.92F, 0.95F, 1.0F, 0.0F, 0.0F, alpha, alpha);
        }
    }

    /** A dust ring rolling out over the ground under the clash (skipped in the air: ground is NaN). */
    private static void groundDust(VertexConsumer out, Matrix4f m, Fx f, Vec3 cam, float k, float reach, float fade) {
        if (Float.isNaN(f.ground) || fade <= 0.01F) {
            return;
        }
        Vector3f c = new Vector3f((float) (f.at.f_82479_ - cam.f_82479_), (float) (f.ground + 0.06D - cam.f_82480_), (float) (f.at.f_82481_ - cam.f_82481_));
        float r = 0.5F + reach * ease(k);
        float w = 0.5F + 0.6F * k;
        float alpha = 0.55F * (1.0F - k) * fade;
        Vector3f x = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f z = new Vector3f(0.0F, 0.0F, 1.0F);
        Random rnd = new Random(f.seed + 31);
        int seg = 36;
        float[] rag = new float[seg + 1];
        for (int i = 0; i < seg; i++) {
            rag[i] = 0.75F + rnd.nextFloat() * 0.5F;
        }
        rag[seg] = rag[0];
        for (int i = 0; i < seg; i++) {
            Vector3f d0 = dir(x, z, i * Math.PI * 2.0D / seg);
            Vector3f d1 = dir(x, z, (i + 1) * Math.PI * 2.0D / seg);
            float r0 = r * rag[i];
            float r1 = r * rag[i + 1];
            // Inner soft edge -> dense middle -> outer soft edge, lifted a little at the outside like a rolling cloud.
            Vector3f i0 = at(c, d0, Math.max(0.0F, r0 - w));
            Vector3f i1 = at(c, d1, Math.max(0.0F, r1 - w));
            Vector3f m0 = at(c, d0, r0).add(0.0F, 0.15F, 0.0F);
            Vector3f m1 = at(c, d1, r1).add(0.0F, 0.15F, 0.0F);
            Vector3f o0 = at(c, d0, r0 + w * 0.6F).add(0.0F, 0.35F, 0.0F);
            Vector3f o1 = at(c, d1, r1 + w * 0.6F).add(0.0F, 0.35F, 0.0F);
            quad(out, m, i0, i1, m1, m0, 0.62F, 0.57F, 0.5F, 0.0F, 0.0F, alpha, alpha);
            quad(out, m, m0, m1, o1, o0, 0.62F, 0.57F, 0.5F, alpha, alpha, 0.0F, 0.0F);
        }
    }

    /** Sparks flung out mostly across the plane, falling a little; bias pushes them along the axis (+ or -). */
    private static void sparks(VertexConsumer out, Matrix4f m, Vector3f c, Vector3f axis, Vector3f side, Random r, int n,
                               float age, float bias, float born) {
        float t = age - born;
        if (t < 0.0F) {
            return;
        }
        for (int i = 0; i < n; i++) {
            float life = 6.0F + r.nextFloat() * 6.0F;
            double a = r.nextDouble() * Math.PI * 2.0D;
            float speed = 0.25F + r.nextFloat() * 0.35F;
            float along = (r.nextFloat() - 0.5F) * 0.5F + bias * (0.5F + r.nextFloat() * 0.6F);
            Vector3f v = new Vector3f(side).mul((float) Math.cos(a)).add(0.0F, (float) Math.sin(a) * 0.8F + 0.1F, 0.0F)
                    .add(new Vector3f(axis).mul(along)).normalize().mul(speed);
            if (t > life) {
                continue;
            }
            float k = t / life;
            Vector3f head = pos(c, v, t);
            Vector3f tailP = pos(c, v, Math.max(0.0F, t - 1.6F));
            line(out, m, tailP, head, 0.025F * (1.0F - k * 0.5F), 1.0F, 0.8F, 0.45F, 1.0F - k);
        }
    }

    /** A steady stream of sparks for a held clash: a few new ones every tick. */
    private static void streamSparks(VertexConsumer out, Matrix4f m, Vector3f c, Fx f, Vector3f side, float age, int perTick, float fade) {
        int nowTick = (int) age;
        for (int j = Math.max(0, nowTick - 10); j <= Math.min(nowTick, f.life); j++) {
            Random r = new Random(f.seed + j * 104729L);
            for (int s = 0; s < perTick; s++) {
                float t = age - j - r.nextFloat();
                float life = 5.0F + r.nextFloat() * 5.0F;
                double a = r.nextDouble() * Math.PI * 2.0D;
                float speed = 0.2F + r.nextFloat() * 0.3F;
                Vector3f v = new Vector3f(side).mul((float) Math.cos(a)).add(0.0F, (float) Math.sin(a) * 0.8F + 0.1F, 0.0F)
                        .add(new Vector3f(f.axis).mul((r.nextFloat() - 0.5F) * 0.4F)).normalize().mul(speed);
                if (t < 0.0F || t > life) {
                    continue;
                }
                float k = t / life;
                line(out, m, pos(c, v, Math.max(0.0F, t - 1.4F)), pos(c, v, t), 0.02F, 1.0F, 0.82F, 0.5F, (1.0F - k) * fade);
            }
        }
    }

    private static Vector3f pos(Vector3f c, Vector3f v, float t) {
        return new Vector3f(c).add(new Vector3f(v).mul(t)).add(0.0F, -0.02F * t * t, 0.0F);
    }

    /** A thin camera-facing line from a to b. */
    private static void line(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float cr, float cg, float cb, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        Vector3f seg = new Vector3f(b).sub(a);
        Vector3f e = new Vector3f(seg).cross(a);
        if (e.lengthSquared() < 1.0E-8F) {
            return;
        }
        e.normalize().mul(w);
        quad(out, m, new Vector3f(a).sub(e), new Vector3f(a).add(e), new Vector3f(b).add(e), new Vector3f(b).sub(e), cr, cg, cb, 0.0F, 0.0F, alpha, alpha);
    }

    private static Vector3f dir(Vector3f u, Vector3f v, double a) {
        return new Vector3f(u).mul((float) Math.cos(a)).add(new Vector3f(v).mul((float) Math.sin(a)));
    }

    private static Vector3f at(Vector3f c, Vector3f d, float r) {
        return new Vector3f(c).add(new Vector3f(d).mul(r));
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    /** One quad, both windings; per-corner alpha a0..a3. */
    private static void quad(VertexConsumer out, Matrix4f m, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                             float r, float g, float b, float a0, float a1, float a2, float a3) {
        v(out, m, p0, r, g, b, a0);
        v(out, m, p1, r, g, b, a1);
        v(out, m, p2, r, g, b, a2);
        v(out, m, p3, r, g, b, a3);
        v(out, m, p3, r, g, b, a3);
        v(out, m, p2, r, g, b, a2);
        v(out, m, p1, r, g, b, a1);
        v(out, m, p0, r, g, b, a0);
    }

    private static void v(VertexConsumer out, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, b, a).m_5752_();
    }
}
