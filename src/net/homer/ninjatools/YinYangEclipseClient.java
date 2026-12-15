package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Yin-Yang Release: Eclipse on screen (YinYangEclipse). Everything follows the ultimate's age, so every watcher sees the
 * same thing:
 * - the sky goes dark round the watcher (a dark shell just round the camera, drawn after the world and before the suns,
 *   so the world and the sky dim and the suns don't);
 * - a white sun and a black sun fly up out of the caster's raised hands to high over the target point, then circle
 *   each other faster and tighter, leaving white and black trails (a turning yin-yang seen from below);
 * - they meet in an eclipse: black disc, thin white rim, a white corona with flickering streamers, black lightning with
 *   white cores, light being drained up into it from the ground;
 * - the hands come down and the eclipse pours down as one pillar (white glow, black core), a white flash, a white
 *   shockwave ring with a black edge across the ground, black and white specks.
 *
 * SRG names: m_91087_ getInstance, f_91073_ level, m_6815_ getEntity, m_90583_ Camera.getPosition, m_85850_ last,
 * m_252922_ pose, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_269166_
 * debugQuads, m_110502_ lightning, m_252986_ vertex(Matrix4f), m_85950_ color(float), m_5752_ endVertex.
 */
final class YinYangEclipseClient {
    private static final class State {
        Vec3 caster, ground;
        int age, heard;
        boolean burst;
    }

    private static final Map<Integer, State> ECLIPSES = new HashMap<>();
    private static int ticks;
    private static Object lastLevel;

    private YinYangEclipseClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, YinYangEclipseClient::onTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, YinYangEclipseClient::onRender);
    }

    static void update(int caster, Vec3 casterPos, Vec3 ground, int age) {
        if (age < 0) {
            ECLIPSES.remove(caster);
            return;
        }
        State s = ECLIPSES.computeIfAbsent(caster, k -> new State());
        s.caster = casterPos;
        s.ground = ground;
        s.age = age;
        s.heard = ticks;
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ticks++;
        Object level = Minecraft.m_91087_().f_91073_;
        if (level != lastLevel) {
            lastLevel = level;
            ECLIPSES.clear();
        }
        ECLIPSES.values().removeIf(s -> ticks - s.heard > 3);
        for (State s : ECLIPSES.values()) {
            if (!s.burst && s.age >= YinYangEclipse.IMPACT) {
                s.burst = true;
                Vec3 g = s.ground;
                for (int i = 0; i < 260; i++) {
                    double a = i * 2.39996D;
                    double d = Math.sqrt(i / 260.0D) * YinYangEclipse.HIT_R;
                    YinYangClient.speck(g.f_82479_ + Math.cos(a) * d, g.f_82480_ + 0.3D, g.f_82481_ + Math.sin(a) * d, 0.8F, 0.06F, i % 2 == 0, 2.2F);
                }
            }
        }
    }

    // ---------------------------------------------------------------- the timeline (age in ticks, with the partial tick)

    private static float ease(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return k * k * (3.0F - 2.0F * k);
    }

    private static float easeOut(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
    }

    /** How dark the sky is (0..0.68). */
    static float darkness(float a) {
        if (a < YinYangEclipse.RISE) {
            return 0.0F;
        }
        float full = 0.68F;
        if (a < YinYangEclipse.MERGE) {
            return full * ease((a - YinYangEclipse.RISE) / (YinYangEclipse.MERGE - YinYangEclipse.RISE));
        }
        if (a < YinYangEclipse.IMPACT) {
            return full;
        }
        return full * (1.0F - ease((a - YinYangEclipse.IMPACT) / 34.0F));
    }

    /** The white flash as the pillar hits. */
    static float flash(float a) {
        float t = a - YinYangEclipse.IMPACT;
        return t < 0.0F || t > 9.0F ? 0.0F : 0.5F * (1.0F - t / 9.0F);
    }

    private static Vec3 top(State s) {
        return s.ground.m_82520_(0.0D, YinYangEclipse.HIGH, 0.0D);
    }

    /** Sideways to the caster's line to the target: where the suns spread out. */
    private static double startAngle(State s) {
        return Math.atan2(s.ground.f_82481_ - s.caster.f_82481_, s.ground.f_82479_ - s.caster.f_82479_) + Math.PI / 2.0D;
    }

    /** Sun i (0 white, 1 black) at age a, before they meet. */
    static Vec3 sun(State s, float a, int i) {
        Vec3 top = top(s);
        double a0 = startAngle(s) + i * Math.PI;
        if (a < YinYangEclipse.RISE) {
            float k = ease(a / YinYangEclipse.RISE);
            Vec3 hands = s.caster.m_82520_(Math.cos(a0) * 0.5D, 2.6D, Math.sin(a0) * 0.5D);
            Vec3 end = top.m_82520_(Math.cos(a0) * YinYangEclipse.ORBIT, 0.0D, Math.sin(a0) * YinYangEclipse.ORBIT);
            Vec3 ctrl = hands.m_82549_(end).m_82490_(0.5D).m_82520_(0.0D, 8.0D, 0.0D);
            // Quadratic curve: up out of the hands, over, and down onto the circle.
            Vec3 p1 = hands.m_82549_(ctrl.m_82546_(hands).m_82490_(k));
            Vec3 p2 = ctrl.m_82549_(end.m_82546_(ctrl).m_82490_(k));
            return p1.m_82549_(p2.m_82546_(p1).m_82490_(k));
        }
        float t = Math.min(a, YinYangEclipse.MERGE) - YinYangEclipse.RISE;
        float span = YinYangEclipse.MERGE - YinYangEclipse.RISE;
        double ang = a0 + 0.06D * t + 0.0022D * t * t;
        double r = YinYangEclipse.ORBIT * (1.0F - ease(t / span));
        double bob = 0.6D * Math.sin(t * 0.21D + i * Math.PI) * (1.0F - t / span);
        return top.m_82520_(Math.cos(ang) * r, bob, Math.sin(ang) * r);
    }

    static float sunRadius(float a) {
        if (a < YinYangEclipse.RISE) {
            return 0.3F + 1.9F * easeOut(a / YinYangEclipse.RISE);
        }
        return 2.2F + 0.6F * ease((a - YinYangEclipse.RISE) / (YinYangEclipse.MERGE - YinYangEclipse.RISE));
    }

    /** The eclipse's radius (merged), shrinking a little before the fall, then gone into the pillar. */
    static float eclipseRadius(float a) {
        float r = 2.8F + 1.4F * easeOut((a - YinYangEclipse.MERGE) / 8.0F);
        if (a > YinYangEclipse.FALL - 8) {
            r *= 1.0F - 0.25F * ease((a - (YinYangEclipse.FALL - 8)) / 8.0F);
        }
        if (a > YinYangEclipse.FALL) {
            r *= 1.0F - ease((a - YinYangEclipse.FALL) / (YinYangEclipse.IMPACT - YinYangEclipse.FALL + 2.0F));
        }
        return r;
    }

    // ---------------------------------------------------------------- drawing

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ECLIPSES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        float partial = event.getPartialTick();

        // 1) The sky going dark (and the flash), strongest close by.
        float dark = 0.0F, white = 0.0F;
        for (State s : ECLIPSES.values()) {
            float a = s.age + partial;
            double d = cam.m_82554_(s.ground);
            float near = d < 64.0D ? 1.0F : (float) Math.max(0.0D, 1.0D - (d - 64.0D) / 64.0D);
            dark = Math.max(dark, darkness(a) * near);
            white = Math.max(white, flash(a) * near);
        }
        if (dark > 0.005F || white > 0.005F) {
            VertexConsumer shell = buffers.m_6299_(FxTypes.SOFT);
            if (dark > 0.005F) {
                ParentChildClient.globe(shell, m, new Vector3f(), 0.5F, 0.01F, 0.01F, 0.035F, dark);
            }
            if (white > 0.005F) {
                ParentChildClient.globe(shell, m, new Vector3f(), 0.45F, 1.0F, 1.0F, 1.0F, white);
            }
            buffers.m_109912_(FxTypes.SOFT);
        }

        // 2) Trails (see-through, no depth written, so they stack).
        VertexConsumer soft = buffers.m_6299_(FxTypes.SOFT);
        for (State s : ECLIPSES.values()) {
            float a = s.age + partial;
            if (a >= YinYangEclipse.RISE * 0.4F && a < YinYangEclipse.MERGE + 2) {
                for (int i = 0; i < 2; i++) {
                    trail(soft, m, s, a, i, cam);
                }
            }
            if (a >= YinYangEclipse.MERGE && a < YinYangEclipse.FALL) {
                drain(soft, m, s, a, cam);
            }
        }
        buffers.m_109912_(FxTypes.SOFT);

        // 3) The solid bodies: suns, the eclipse, the pillar's core, the shockwave rings.
        VertexConsumer solid = buffers.m_6299_(RenderType.m_269166_());
        for (State s : ECLIPSES.values()) {
            float a = s.age + partial;
            if (a < YinYangEclipse.MERGE) {
                float r = sunRadius(a);
                Vector3f w = rel(sun(s, a, 0), cam);
                Vector3f b = rel(sun(s, a, 1), cam);
                ParentChildClient.globe(solid, m, w, r, 1.0F, 1.0F, 1.0F, 1.0F);
                ParentChildClient.band(solid, m, b, toCam(b), r * 0.98F, r * 1.5F, 0.0F, 0.0F, 0.0F, 0.7F, 0.0F);
                ParentChildClient.globe(solid, m, b, r, 0.015F, 0.015F, 0.025F, 1.0F);
                if (a > YinYangEclipse.RISE) {
                    lightning(solid, m, b, r, a, 0.4F + 0.6F * (a - YinYangEclipse.RISE) / (YinYangEclipse.MERGE - YinYangEclipse.RISE), s, false);
                }
            } else if (a < YinYangEclipse.IMPACT) {
                float r = eclipseRadius(a);
                Vector3f c = rel(top(s), cam);
                if (r > 0.05F) {
                    // Black disc, thin white rim round it (a flat ring facing you, not a shell that would hide the black).
                    ParentChildClient.globe(solid, m, c, r, 0.0F, 0.0F, 0.0F, 1.0F);
                    ParentChildClient.band(solid, m, c, toCam(c), r * 0.995F, r * 1.07F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F);
                    lightning(solid, m, c, r, a, 1.0F, s, true);
                }
            }
            if (a >= YinYangEclipse.FALL) {
                pillarCore(solid, m, s, a, cam);
            }
            if (a >= YinYangEclipse.IMPACT) {
                shockwave(solid, m, s, a, cam);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());

        // 4) Light: the white sun's glow, the eclipse corona, the pillar's glow.
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (State s : ECLIPSES.values()) {
            float a = s.age + partial;
            if (a < YinYangEclipse.MERGE) {
                float r = sunRadius(a);
                Vector3f w = rel(sun(s, a, 0), cam);
                ParentChildClient.band(glow, m, w, toCam(w), r * 0.95F, r * 1.7F, 1.0F, 1.0F, 1.0F, 0.75F, 0.0F);
                ParentChildClient.band(glow, m, w, toCam(w), r * 1.7F, r * 3.2F, 0.92F, 0.92F, 1.0F, 0.22F, 0.0F);
            } else if (a < YinYangEclipse.IMPACT) {
                corona(glow, m, rel(top(s), cam), eclipseRadius(a), a, s);
            }
            if (a >= YinYangEclipse.FALL) {
                pillarGlow(glow, m, s, a, cam);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    /** Behind each sun: a tapering ribbon along where it has just been. */
    private static void trail(VertexConsumer out, Matrix4f m, State s, float a, int i, Vec3 cam) {
        float c = i == 0 ? 1.0F : 0.02F;
        int n = 16;
        Vector3f prev = null;
        for (int j = 0; j <= n; j++) {
            float at = a - j * 0.9F;
            if (at < 0.0F) {
                break;
            }
            Vector3f p = rel(sun(s, at, i), cam);
            if (prev != null) {
                float k = 1.0F - j / (float) n;
                ribbon(out, m, prev, p, sunRadius(a) * 0.55F * k, c, c, i == 0 ? 1.0F : 0.04F, 0.75F * k);
            }
            prev = p;
        }
    }

    /** Light drained up from the ground into the eclipse: thin white streaks rising from a wide circle. */
    private static void drain(VertexConsumer out, Matrix4f m, State s, float a, Vec3 cam) {
        Random rr = new Random(173L);
        Vec3 top = top(s);
        for (int i = 0; i < 26; i++) {
            double ang = rr.nextDouble() * Math.PI * 2.0D;
            double far = 9.0D + rr.nextDouble() * 5.0D;
            float period = 16.0F + rr.nextFloat() * 10.0F;
            float p = ((a + rr.nextFloat() * period) / period) % 1.0F;
            Vector3f prev = null;
            for (int seg = 0; seg <= 5; seg++) {
                float q = Math.min(1.0F, p + seg * 0.05F);
                // Up and in, curving toward the eclipse.
                double r = far * (1.0D - q * q);
                double y = q * YinYangEclipse.HIGH;
                double tw = ang + q * 1.2D;
                Vec3 at = s.ground.m_82520_(Math.cos(tw) * r, y, Math.sin(tw) * r);
                if (at.f_82480_ > top.f_82480_) {
                    break;
                }
                Vector3f v = rel(at, cam);
                if (prev != null) {
                    ribbon(out, m, prev, v, 0.05F, 1.0F, 1.0F, 1.0F, 0.85F * (1.0F - seg / 6.0F));
                }
                prev = v;
            }
        }
    }

    /** Black bolts with a white-hot core licking off the black sun / the eclipse, re-rolled every other tick. */
    private static void lightning(VertexConsumer out, Matrix4f m, Vector3f c, float r, float a, float k, State s, boolean big) {
        int frame = (int) (a / 2.0F);
        Random rnd = new Random(s.hashCode() * 7919L + frame * 31L + (big ? 5 : 0));
        List<Vector3f[]> lines = new ArrayList<>();
        int bolts = big ? 10 : 2 + Math.round(5.0F * k);
        float reach = r * (big ? 1.9F : 1.2F);
        for (int i = 0; i < bolts; i++) {
            Vector3f dir = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize();
            float len = reach * (0.4F + rnd.nextFloat() * 0.8F) * k;
            ChidoriLook.jagged(new Vector3f(dir).mul(r * 1.02F).add(c), new Vector3f(dir).mul(r + len).add(c), rnd, lines, len > reach * 0.8F);
        }
        float w = big ? 0.09F : 0.05F;
        for (Vector3f[] l : lines) {
            ribbon(out, m, l[0], l[1], w, 0.02F, 0.0F, 0.03F, 0.95F);
        }
        for (Vector3f[] l : lines) {
            ribbon(out, m, l[0], l[1], w * 0.28F, 1.0F, 1.0F, 1.0F, 0.95F);
        }
    }

    /** The eclipse's corona: a soft white halo round the black disc and flickering streamers. */
    private static void corona(VertexConsumer out, Matrix4f m, Vector3f c, float r, float a, State s) {
        if (r < 0.05F) {
            return;
        }
        Vector3f view = toCam(c);
        ParentChildClient.band(out, m, c, view, r * 1.02F, r * 1.5F, 1.0F, 1.0F, 1.0F, 0.9F, 0.0F);
        ParentChildClient.band(out, m, c, view, r * 1.5F, r * 2.6F, 0.9F, 0.92F, 1.0F, 0.3F, 0.0F);
        Vector3f u = new Vector3f(view).cross(0.0F, 1.0F, 0.0F);
        if (u.lengthSquared() < 1.0E-4F) {
            u.set(1.0F, 0.0F, 0.0F);
        }
        u.normalize();
        Vector3f v = new Vector3f(u).cross(view).normalize();
        Random rnd = new Random(s.hashCode() * 31L + (int) (a / 2.0F));
        for (int i = 0; i < 28; i++) {
            float ang = (i + rnd.nextFloat() * 0.6F) / 28.0F * 6.2832F;
            Vector3f dir = new Vector3f(u).mul((float) Math.cos(ang)).add(new Vector3f(v).mul((float) Math.sin(ang)));
            float len = r * (0.5F + rnd.nextFloat() * (rnd.nextFloat() < 0.2F ? 2.2F : 1.0F));
            ribbon(out, m, new Vector3f(dir).mul(r * 1.04F).add(c), new Vector3f(dir).mul(r * 1.04F + len).add(c), 0.06F + 0.05F * rnd.nextFloat(),
                    1.0F, 1.0F, 1.0F, 0.55F);
        }
    }

    /** The pillar's bottom on the way down (FALL..IMPACT), then on the ground. */
    private static double pillarBottom(State s, float a) {
        float k = ease((a - YinYangEclipse.FALL) / (YinYangEclipse.IMPACT - YinYangEclipse.FALL));
        return top(s).f_82480_ - YinYangEclipse.HIGH * k;
    }

    private static float pillarWidth(float a) {
        if (a < YinYangEclipse.IMPACT) {
            return 2.4F;
        }
        float t = a - YinYangEclipse.IMPACT;
        if (t < 4.0F) {
            return 2.4F + 1.8F * easeOut(t / 4.0F);
        }
        return 4.2F * (1.0F - ease((t - 4.0F) / 26.0F));
    }

    private static void pillarCore(VertexConsumer out, Matrix4f m, State s, float a, Vec3 cam) {
        float w = pillarWidth(a);
        if (w < 0.02F) {
            return;
        }
        Vec3 top = top(s).m_82520_(0.0D, 6.0D, 0.0D);
        Vector3f t = rel(top, cam);
        Vector3f b = rel(new Vec3(top.f_82479_, pillarBottom(s, a), top.f_82481_), cam);
        ribbon(out, m, t, b, w * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F);
        ribbon(out, m, t, b, w * 0.16F, 0.0F, 0.0F, 0.0F, 1.0F);
    }

    private static void pillarGlow(VertexConsumer out, Matrix4f m, State s, float a, Vec3 cam) {
        float w = pillarWidth(a);
        if (w < 0.02F) {
            return;
        }
        Vec3 top = top(s).m_82520_(0.0D, 6.0D, 0.0D);
        Vector3f t = rel(top, cam);
        Vector3f b = rel(new Vec3(top.f_82479_, pillarBottom(s, a), top.f_82481_), cam);
        ribbon(out, m, t, b, w * 1.1F, 1.0F, 1.0F, 1.0F, 0.55F);
        ribbon(out, m, t, b, w * 1.9F, 0.9F, 0.92F, 1.0F, 0.2F);
    }

    /** White rings racing out across the ground with a black inner edge. */
    private static void shockwave(VertexConsumer out, Matrix4f m, State s, float a, Vec3 cam) {
        Vector3f c = rel(s.ground.m_82520_(0.0D, 0.12D, 0.0D), cam);
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        for (int i = 0; i < 2; i++) {
            float t = (a - YinYangEclipse.IMPACT) / (i == 0 ? 14.0F : 22.0F);
            if (t >= 1.0F) {
                continue;
            }
            float rr = (float) (YinYangEclipse.HIT_R * 1.8D) * easeOut(t);
            float fade = 1.0F - t;
            ParentChildClient.band(out, m, c, up, rr * 0.86F, rr, 1.0F, 1.0F, 1.0F, 0.95F * fade, 0.0F);
            ParentChildClient.band(out, m, c, up, rr * 0.8F, rr * 0.86F, 0.0F, 0.0F, 0.0F, 0.9F * fade, 0.9F * fade);
        }
    }

    // ---------------------------------------------------------------- small helpers

    private static Vector3f toCam(Vector3f c) {
        Vector3f v = new Vector3f(c).negate();
        return v.lengthSquared() > 1.0E-6F ? v.normalize() : new Vector3f(0.0F, 0.0F, 1.0F);
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    /** A flat strip from a to b, w either side, turned to face the camera; both ways round. */
    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float alpha) {
        Vector3f along = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(along).cross(new Vector3f(a).negate());
        if (side.lengthSquared() < 1.0E-10F) {
            return;
        }
        side.normalize().mul(w);
        Vector3f[] q = {new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side)};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }
}
