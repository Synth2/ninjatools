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
import java.util.Iterator;
import java.util.List;

/**
 * Celestial Air Slice's light on screen (AirSlice; NinjaNet.AirSliceFx), additive (lightning render type):
 * - MARK: a Flying Thunder God seal glowing on the ground under a kunai (a ring, the formula's spokes, a bright core);
 *   it flares when you warp onto it (a second MARK at the same spot, short).
 * - LINE: the cut, a bright yellow-white streak from kunai to kunai at chest height: a flat blade of light that
 *   lingers and thins; all of them together draw the star over the circle.
 * - STAR: the finish: the whole eight-point star lit on the ground round the circle, then fading.
 */
final class AirSliceClient {
    static final int MARK = 0;
    static final int LINE = 1;
    static final int STAR = 2;
    /** A hit: light spikes bursting out of a (b.x = size, b.y = 1: blue, else gold). */
    static final int HIT = 3;
    /** LINE in Rasengan blue (Rasen-Flash's trail). */
    static final int BLUE_LINE = 4;
    /** A thin blue chakra streak (the chakra dash's trail). */
    static final int THIN_BLUE = 5;
    /** A thin white speed line a -> b (Eight Gates moves' blinks and flights, 4.244). */
    static final int WHITE_LINE = 6;
    /** White wind spiralling round a vertical axis: a = bottom centre, b = (radius, height, turns) (Front Lotus). */
    static final int SPIRAL = 7;
    /** A burst of red chakra steam at a, b.x = size, b.y = 1 for blue (7th Gate aura) (8th Gate). */
    static final int STEAM = 8;
    /** A bandage a -> b: a thick off-white ribbon with darker wrap lines (Hidden Lotus yo-yo). */
    static final int BANDAGE = 9;
    /** Ground cracks radiating from a, b.x = length (8th Gate Blitz hits): dark jagged lines lying on the ground. */
    static final int CRACK = 10;
    /**
     * Celestial Air Slice pass (4.284/4.285, the user's Storm reference): a curved light trail a -> b passing through c
     * (the target's chest; quadratic curve, control 2c - (a+b)/2). Its head moves along with the flying player (FLY, the
     * same curve in ARC_HEAD ticks), then it thins and fades; white core, orange-gold edges, thickest in the middle.
     * Segments right at the camera are skipped (first person: the head is at your own chest).
     */
    static final int ARC = 11;
    private static final float ARC_HEAD = 3.0F;
    private static final int ARC_SEGMENTS = 24;
    private static final float ARC_CAMERA_SKIP = 1.3F;
    /**
     * Sent only to the flying player (4.285): fly yourself along the ARC curve a -> b through c (chest points) in `life`
     * ticks. Your own client steers you every tick (motion = next point - where you are), so the movement is smooth on
     * your screen and collides with blocks like normal movement (a wall just stops that pass; the next starts with a warp).
     */
    static final int FLY = 12;
    /** Chest height above the feet, the curve is drawn and flown at chest height. */
    static final double FLY_CHEST = 1.0D;
    /**
     * 4.302: the caster's body is not drawn during the passes (user: "the character completely disappears and there's
     * only the yellow lines"): a.x = entity id, life = ticks hidden (0 = show again). Body, armor, held items, name tag
     * (RenderLivingEvent) and, on your own screen, your first-person hand. The ground shadow: the server sets them
     * invisible for the same ticks (vanilla skips the shadow of invisible entities, nothing else does).
     */
    static final int HIDE = 13;
    /** Hidden entity id -> game time it shows again. */
    private static final java.util.Map<Integer, Long> HIDDEN = new java.util.HashMap<>();
    private static Vec3 flyA;
    private static Vec3 flyP;
    private static Vec3 flyB;
    private static long flyStart;
    private static int flyTicks;

    /** Entities leaving a chakra dash trail: id -> ticks left, and where they were last tick. */
    private static final java.util.Map<Integer, Integer> TRAILS = new java.util.HashMap<>();
    private static final java.util.Map<Integer, Vec3> TRAIL_LAST = new java.util.HashMap<>();

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/dash");
    /** Segments laid per trail, logged when it ends ("[ninjatools/dash] trail ... segments"). */
    private static final java.util.Map<Integer, Integer> TRAIL_SEGMENTS = new java.util.HashMap<>();

    /** A chakra dash trail behind entity id for ticks: started by your own client at once, and by the server for others. */
    static void trail(int id, int ticks) {
        Integer left = TRAILS.get(id);
        if (left == null) {
            TRAIL_LAST.remove(id);
            TRAIL_SEGMENTS.put(id, 0);
        }
        TRAILS.put(id, Math.max(ticks, left == null ? 0 : left));
    }

    /** Before your player ticks: steer it to the next point of the FLY curve. */
    private static void flyTick() {
        Minecraft mc = Minecraft.m_91087_();
        net.minecraft.client.player.LocalPlayer p = mc.f_91074_;
        if (flyTicks <= 0 || p == null || mc.f_91073_ == null) {
            flyTicks = 0;
            return;
        }
        long n = mc.f_91073_.m_46467_() - flyStart + 1;
        if (n > flyTicks || n < 1) {
            // Stop dead at the end (then fall normally).
            p.m_20334_(0.0D, Math.min(0.0D, p.m_20184_().f_82480_), 0.0D);
            flyTicks = 0;
            return;
        }
        double t = n / (double) flyTicks;
        double u = 1.0D - t;
        Vec3 chest = flyA.m_82490_(u * u).m_82549_(flyP.m_82490_(2.0D * u * t)).m_82549_(flyB.m_82490_(t * t));
        Vec3 v = chest.m_82520_(0.0D, -FLY_CHEST, 0.0D).m_82546_(p.m_20182_());
        p.m_20256_(v);
        p.f_19789_ = 0.0F;
    }

    private static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) {
            flyTick();
            return;
        }
        // Left the world: hidden ids mean nothing in the next one (game times differ; 4.305.1).
        if (Minecraft.m_91087_().f_91073_ == null && !HIDDEN.isEmpty()) {
            HIDDEN.clear();
        }
        if (TRAILS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            TRAILS.clear();
            TRAIL_LAST.clear();
            return;
        }
        for (java.util.Iterator<java.util.Map.Entry<Integer, Integer>> it = TRAILS.entrySet().iterator(); it.hasNext(); ) {
            java.util.Map.Entry<Integer, Integer> e = it.next();
            net.minecraft.world.entity.Entity ent = mc.f_91073_.m_6815_(e.getKey());
            if (ent == null || e.getValue() <= 0) {
                TRAIL_LAST.remove(e.getKey());
                Integer n = TRAIL_SEGMENTS.remove(e.getKey());
                LOG.info("trail on {}: {} segments", ent == null ? "gone entity" : ent.m_7755_().getString(), n);
                it.remove();
                continue;
            }
            e.setValue(e.getValue() - 1);
            Vec3 now = ent.m_20182_().m_82520_(0.0D, ent.m_20206_() * 0.55D, 0.0D);
            Vec3 was = TRAIL_LAST.put(e.getKey(), now);
            // Only while actually going fast: no trail once you've stopped.
            if (was != null && was.m_82554_(now) > 0.6D) {
                add(THIN_BLUE, was.f_82479_, was.f_82480_, was.f_82481_, now.f_82479_, now.f_82480_, now.f_82481_, 8);
                TRAIL_SEGMENTS.merge(e.getKey(), 1, Integer::sum);
            }
        }
    }

    private record Fx(int kind, Vec3 a, Vec3 b, Vec3 c, double start, int life) {
    }

    private static final List<Fx> FX = new ArrayList<>();

    private AirSliceClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, AirSliceClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(AirSliceClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
                net.minecraftforge.client.event.RenderLivingEvent.Pre.class, AirSliceClient::hideBody);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false,
                net.minecraftforge.client.event.RenderHandEvent.class, AirSliceClient::hideHand);
    }

    private static boolean hidden(net.minecraft.world.entity.Entity e) {
        if (HIDDEN.isEmpty() || e == null || e.m_9236_() == null) {
            return false;
        }
        Long until = HIDDEN.get(e.m_19879_());
        if (until == null) {
            return false;
        }
        // Over, or a stamp from another world's clock (a hide never lasts more than a few seconds).
        long now = e.m_9236_().m_46467_();
        if (now >= until || until - now > 200L) {
            HIDDEN.remove(e.m_19879_());
            return false;
        }
        return true;
    }

    private static void hideBody(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> event) {
        if (hidden(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void hideHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (hidden(Minecraft.m_91087_().f_91074_)) {
            event.setCanceled(true);
        }
    }

    static void add(int kind, double x, double y, double z, double x2, double y2, double z2, int life) {
        add(kind, x, y, z, x2, y2, z2, Vec3.f_82478_, life);
    }

    static void add(int kind, double x, double y, double z, double x2, double y2, double z2, Vec3 c, int life) {
        Minecraft mc = Minecraft.m_91087_();
        if (kind == HIDE) {
            if (mc.f_91073_ != null) {
                if (life <= 0) {
                    HIDDEN.remove((int) x);
                } else {
                    HIDDEN.put((int) x, mc.f_91073_.m_46467_() + life);
                }
                LOG.info("[airslice] entity {} {}", (int) x, life <= 0 ? "shown" : "hidden for " + life + " ticks");
            }
            return;
        }
        if (kind == FLY) {
            if (mc.f_91073_ != null) {
                flyA = new Vec3(x, y, z);
                flyB = new Vec3(x2, y2, z2);
                flyP = c.m_82490_(2.0D).m_82546_(flyA.m_82549_(flyB).m_82490_(0.5D));
                flyStart = mc.f_91073_.m_46467_();
                flyTicks = life;
            }
            return;
        }
        if (mc.f_91073_ != null && FX.size() < 200) {
            FX.add(new Fx(kind, new Vec3(x, y, z), new Vec3(x2, y2, z2), c, mc.f_91073_.m_46467_(), life));
        }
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
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        // The dash trail's body first: solid blue, not additive (an additive line on bright daylight grass adds
        // almost nothing; 4.215-4.218 drew only that, and the user saw no trail at all).
        VertexConsumer body = null;
        for (Fx f : FX) {
            float age = EffectTime.age(f.start, now);
            if (f.kind != THIN_BLUE && f.kind != CRACK || age < 0.0F || age > f.life) {
                continue;
            }
            if (body == null) {
                body = buffers.m_6299_(RenderType.m_269166_());
            }
            if (f.kind == CRACK) {
                crack(body, m, f, age / f.life, cam);
                continue;
            }
            float k = age / f.life;
            float fade = 1.0F - k;
            Vector3f a = rel(f.a, cam);
            Vector3f b = rel(f.b, cam);
            float w = 0.42F * (1.0F - k * 0.6F);
            uprightQuad(body, m, new Vector3f(a).add(0.0F, -w * 0.5F, 0.0F), new Vector3f(b).add(0.0F, -w * 0.5F, 0.0F), w, 0.12F, 0.42F, 1.0F, 0.8F * fade);
            flatQuad(body, m, a, b, w * 0.6F, 0.12F, 0.42F, 1.0F, 0.6F * fade);
        }
        if (body != null) {
            buffers.m_109912_(RenderType.m_269166_());
        }
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        for (Iterator<Fx> it = FX.iterator(); it.hasNext(); ) {
            Fx f = it.next();
            float age = EffectTime.age(f.start, now);
            if (age > f.life || age < -40.0F) {
                it.remove();
                continue;
            }
            float k = age / f.life;
            switch (f.kind) {
                case MARK -> mark(out, m, f, age, k, cam);
                case LINE -> line(out, m, f, age, k, cam, false);
                case BLUE_LINE -> line(out, m, f, age, k, cam, true);
                case THIN_BLUE -> line(out, m, f, age, k, cam, true, 0.3F);
                case WHITE_LINE -> whiteLine(out, m, f, age, k, cam);
                case SPIRAL -> spiral(out, m, f, age, k, cam);
                case STEAM -> steam(out, m, f, age, k, cam);
                case BANDAGE -> bandage(out, m, f, cam);
                case CRACK -> {
                    // Drawn in the translucent pass above (it darkens); nothing here (the default would draw Minato's star).
                }
                case HIT -> hit(out, m, f, age, k, cam);
                case ARC -> arc(out, m, f, age, k, cam);
                default -> star(out, m, f, age, k, cam);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    /** A seal on the ground at a: ring, eight spokes, a core; b.x = size, b.y = 1 for the flare. */
    private static void mark(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        boolean flare = f.b.f_82480_ > 0.5D;
        float size = (float) f.b.f_82479_ * (flare ? 1.0F + k * 1.2F : Math.min(1.0F, age / 4.0F));
        float fade = flare ? (1.0F - k) : Math.min(1.0F, (f.life - age) / 10.0F);
        float pulse = 0.75F + 0.25F * (float) Math.sin(age * 0.5F);
        float a = (flare ? 0.9F : 0.45F * pulse) * fade;
        Vector3f c = rel(f.a, cam).add(0.0F, 0.06F, 0.0F);
        ring(out, m, c, size, size * 0.12F, 1.0F, 0.85F, 0.3F, a);
        ring(out, m, c, size * 0.55F, size * 0.07F, 1.0F, 0.9F, 0.5F, a * 0.8F);
        float spin = age * 0.05F;
        for (int i = 0; i < 8; i++) {
            double ang = spin + i * Math.PI / 4.0D;
            Vector3f dir = new Vector3f((float) Math.cos(ang), 0.0F, (float) Math.sin(ang));
            flatQuad(out, m, new Vector3f(c).add(new Vector3f(dir).mul(size * 0.55F)), new Vector3f(c).add(new Vector3f(dir).mul(size * 1.25F)),
                    size * 0.05F, 1.0F, 0.85F, 0.35F, a * 0.7F);
        }
        flatQuad(out, m, new Vector3f(c).add(-size * 0.25F, 0.0F, 0.0F), new Vector3f(c).add(size * 0.25F, 0.0F, 0.0F), size * 0.25F,
                1.0F, 0.97F, 0.8F, a);
    }

    /** The cut a -> b: a flat blade of light, white in the middle, gold at the edges, thinning as it fades. */
    /** Spikes of light out of the hit point, quick: long thin blades in fixed random directions. */
    private static void hit(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        boolean blue = f.b.f_82480_ > 0.5D;
        float size = (float) f.b.f_82479_;
        float cr = blue ? 0.45F : 1.0F;
        float cg = blue ? 0.8F : 0.85F;
        float cb = blue ? 1.0F : 0.35F;
        Vector3f c = rel(f.a, cam);
        java.util.Random rnd = new java.util.Random((long) (f.start * 31.0F) ^ Double.doubleToLongBits(f.a.f_82479_));
        float len = size * (0.4F + 0.6F * (float) Math.sqrt(k));
        float fade = 1.0F - k;
        for (int i = 0; i < 10; i++) {
            Vector3f d = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian() * 0.7F, (float) rnd.nextGaussian()).normalize();
            float l = len * (0.5F + rnd.nextFloat());
            Vector3f tip = new Vector3f(c).add(new Vector3f(d).mul(l));
            Vector3f side = new Vector3f(d).cross(0.0F, 1.0F, 0.0F);
            if (side.lengthSquared() < 1.0E-4F) {
                side.set(1.0F, 0.0F, 0.0F);
            }
            side.normalize().mul(size * 0.06F * fade);
            Vector3f up = new Vector3f(d).cross(side).normalize().mul(size * 0.06F * fade);
            quad(out, m,
                    vx(new Vector3f(c).sub(side), 1.0F, 1.0F, 1.0F, 0.95F * fade),
                    vx(new Vector3f(c).add(side), 1.0F, 1.0F, 1.0F, 0.95F * fade),
                    vx(tip, cr, cg, cb, 0.0F),
                    vx(tip, cr, cg, cb, 0.0F));
            quad(out, m,
                    vx(new Vector3f(c).sub(up), 1.0F, 1.0F, 1.0F, 0.95F * fade),
                    vx(new Vector3f(c).add(up), 1.0F, 1.0F, 1.0F, 0.95F * fade),
                    vx(tip, cr, cg, cb, 0.0F),
                    vx(tip, cr, cg, cb, 0.0F));
        }
        ring(out, m, c, size * 0.3F * (0.5F + k), size * 0.04F, cr, cg, cb, 0.8F * fade);
    }

    private static Vector3f curvePoint(Vector3f a, Vector3f p, Vector3f b, float t) {
        float u = 1.0F - t;
        return new Vector3f(a).mul(u * u).add(new Vector3f(p).mul(2.0F * u * t)).add(new Vector3f(b).mul(t * t));
    }

    /** ARC: the curved pass trail (see ARC). */
    private static void arc(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        if (age < 0.0F) {
            return;
        }
        Vector3f a = rel(f.a, cam);
        Vector3f b = rel(f.b, cam);
        Vector3f c = rel(f.c, cam);
        Vector3f p = new Vector3f(c).mul(2.0F).sub(new Vector3f(a).add(b).mul(0.5F));
        float head = Math.min(1.0F, age / ARC_HEAD);
        // Full while the head is moving, then thins and fades.
        float after = Math.max(0.0F, (age - ARC_HEAD) / Math.max(1.0F, f.life - ARC_HEAD));
        float fade = 1.0F - after;
        float width = 0.5F * (1.0F - after * 0.7F);
        Vector3f prev = curvePoint(a, p, b, 0.0F);
        for (int i = 1; i <= ARC_SEGMENTS; i++) {
            float t = i / (float) ARC_SEGMENTS;
            if (t > head + 1.0E-4F) {
                break;
            }
            Vector3f cur = curvePoint(a, p, b, t);
            if (cur.length() < ARC_CAMERA_SKIP && prev.length() < ARC_CAMERA_SKIP + 0.6F) {
                prev = cur;
                continue;
            }
            float taper = 0.35F + 0.65F * (float) Math.sin(Math.PI * t);
            float w = width * taper;
            uprightQuad(out, m, prev, cur, w, 1.0F, 0.6F, 0.15F, 0.55F * fade);
            uprightQuad(out, m, prev, cur, w * 0.35F, 1.0F, 1.0F, 0.92F, 0.9F * fade);
            flatQuad(out, m, prev, cur, w * 0.8F, 1.0F, 0.65F, 0.2F, 0.4F * fade);
            prev = cur;
        }
    }

    private static void line(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam, boolean blue) {
        line(out, m, f, age, k, cam, blue, 0.55F);
    }

    private static void line(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam, boolean blue, float width) {
        float grow = Math.min(1.0F, age / 1.5F);
        Vector3f a = rel(f.a, cam);
        Vector3f b = rel(f.b, cam);
        Vector3f end = new Vector3f(a).lerp(b, grow);
        float fade = 1.0F - k;
        float w = width * (1.0F - k * 0.7F);
        // Upright blade (wide up and down) and a flat one, so it reads from any angle.
        float cr = blue ? 0.35F : 1.0F;
        float cg = blue ? 0.7F : 0.8F;
        float cb = blue ? 1.0F : 0.25F;
        uprightQuad(out, m, a, end, w, cr, cg, cb, 0.55F * fade);
        uprightQuad(out, m, a, end, w * 0.35F, 1.0F, 1.0F, blue ? 1.0F : 0.9F, 0.9F * fade);
        flatQuad(out, m, a, end, w * 0.8F, cr, cg, cb, 0.4F * fade);
    }

    /** A thin white speed line, shooting out from a to b fast, then thinning away. */
    private static void whiteLine(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        float grow = Math.min(1.0F, age / 1.0F);
        Vector3f a = rel(f.a, cam);
        Vector3f end = new Vector3f(a).lerp(rel(f.b, cam), grow);
        Vector3f start = new Vector3f(a).lerp(end, Math.max(0.0F, k * 0.8F));
        float fade = 1.0F - k;
        float w = 0.16F * (1.0F - k * 0.6F);
        uprightQuad(out, m, start, end, w * 2.2F, 0.75F, 0.9F, 1.0F, 0.35F * fade);
        uprightQuad(out, m, start, end, w, 1.0F, 1.0F, 1.0F, 0.95F * fade);
        flatQuad(out, m, start, end, w, 1.0F, 1.0F, 1.0F, 0.6F * fade);
    }

    /** White wind spiralling round the axis up from a: three ribbons turning, radius b.x, height b.y, b.z turns. */
    private static void spiral(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        Vector3f c = rel(f.a, cam);
        float radius = (float) f.b.f_82479_ * (1.0F - 0.35F * k);
        float height = (float) f.b.f_82480_;
        float turns = (float) f.b.f_82481_;
        float fade = 1.0F - k;
        int seg = 32;
        for (int rib = 0; rib < 3; rib++) {
            float base = rib * 2.094F + age * 0.9F;
            for (int i = 0; i < seg; i++) {
                float t0 = i / (float) seg;
                float t1 = (i + 1) / (float) seg;
                float a0 = base + t0 * turns * 6.283F;
                float a1 = base + t1 * turns * 6.283F;
                Vector3f p0 = new Vector3f(c).add((float) Math.cos(a0) * radius, t0 * height, (float) Math.sin(a0) * radius);
                Vector3f p1 = new Vector3f(c).add((float) Math.cos(a1) * radius, t1 * height, (float) Math.sin(a1) * radius);
                float edge = (float) Math.sin(Math.PI * t0);
                uprightQuad(out, m, p0, p1, 0.18F, 1.0F, 1.0F, 1.0F, 0.75F * fade * edge);
                uprightQuad(out, m, p0, p1, 0.4F, 0.8F, 0.9F, 1.0F, 0.25F * fade * edge);
            }
        }
    }

    /** The bandage: a thick off-white ribbon a -> b (both ways up so it reads from anywhere), wrap lines across it. */
    private static void bandage(VertexConsumer out, Matrix4f m, Fx f, Vec3 cam) {
        Vector3f a = rel(f.a, cam);
        Vector3f b = rel(f.b, cam);
        uprightQuad(out, m, a, b, 0.16F, 0.93F, 0.9F, 0.82F, 1.0F);
        flatQuad(out, m, a, b, 0.16F, 0.93F, 0.9F, 0.82F, 1.0F);
        float len = new Vector3f(b).sub(a).length();
        int n = Math.max(2, (int) (len / 0.6F));
        for (int i = 0; i < n; i++) {
            Vector3f p0 = new Vector3f(a).lerp(b, (i + 0.1F) / n);
            Vector3f p1 = new Vector3f(a).lerp(b, (i + 0.25F) / n);
            uprightQuad(out, m, p0, p1, 0.17F, 0.7F, 0.66F, 0.58F, 1.0F);
        }
    }

    /** Dark cracks splitting out over the ground from a (translucent pass, they darken): 6 jagged lines, b.x long. */
    private static void crack(VertexConsumer out, Matrix4f m, Fx f, float k, Vec3 cam) {
        Vector3f c = rel(f.a, cam).add(0.0F, 0.03F, 0.0F);
        float len = (float) f.b.f_82479_ * Math.min(1.0F, k * 6.0F);
        float fade = k < 0.7F ? 1.0F : (1.0F - k) / 0.3F;
        java.util.Random rnd = new java.util.Random((long) (f.a.f_82479_ * 7.0D + f.a.f_82481_ * 13.0D));
        for (int i = 0; i < 6; i++) {
            double ang = (i + rnd.nextDouble() * 0.6D) * Math.PI / 3.0D;
            Vector3f p = new Vector3f(c);
            int steps = 4;
            for (int st = 0; st < steps; st++) {
                ang += (rnd.nextDouble() - 0.5D) * 0.8D;
                Vector3f q = new Vector3f(p).add((float) Math.cos(ang) * len / steps, 0.0F, (float) Math.sin(ang) * len / steps);
                flatQuad(out, m, p, q, 0.09F * (1.0F - st / (float) steps * 0.6F), 0.08F, 0.06F, 0.05F, 0.85F * fade);
                p = q;
            }
        }
    }

    /** Red chakra steam bursting up and out from a: soft red tongues rising and spreading, size b.x. */
    private static void steam(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        Vector3f c = rel(f.a, cam);
        float size = (float) f.b.f_82479_;
        java.util.Random rnd = new java.util.Random((long) (f.a.f_82479_ * 31.0D + f.a.f_82481_ * 17.0D));
        float fade = (1.0F - k) * (1.0F - k);
        for (int i = 0; i < 28; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            float out0 = size * (0.2F + 0.8F * k) * (0.5F + rnd.nextFloat());
            float rise = size * (0.3F + 1.6F * k) * (0.4F + rnd.nextFloat());
            Vector3f base = new Vector3f(c).add((float) Math.cos(ang) * out0, 0.1F, (float) Math.sin(ang) * out0);
            Vector3f tip = new Vector3f(base).add((float) Math.cos(ang) * size * 0.3F, rise, (float) Math.sin(ang) * size * 0.3F);
            boolean blue = f.b.f_82480_ > 0.5D;
            uprightQuad(out, m, base, tip, size * 0.22F, blue ? 0.25F : 1.0F, blue ? 0.55F : 0.25F, blue ? 1.0F : 0.15F, 0.55F * fade);
            uprightQuad(out, m, base, tip, size * 0.08F, blue ? 0.7F : 1.0F, blue ? 0.9F : 0.75F, blue ? 1.0F : 0.6F, 0.7F * fade);
        }
    }

    /** The whole star on the ground round a (b.x = radius): the eight points joined in star order, plus the circle. */
    private static void star(VertexConsumer out, Matrix4f m, Fx f, float age, float k, Vec3 cam) {
        float r = (float) f.b.f_82479_;
        float fade = age < 3.0F ? age / 3.0F : 1.0F - (age - 3.0F) / (f.life - 3.0F);
        Vector3f c = rel(f.a, cam).add(0.0F, 0.08F, 0.0F);
        int[] order = {0, 3, 6, 1, 4, 7, 2, 5, 0};
        for (int i = 0; i < order.length - 1; i++) {
            double a1 = order[i] * Math.PI / 4.0D;
            double a2 = order[i + 1] * Math.PI / 4.0D;
            Vector3f p1 = new Vector3f(c).add((float) Math.cos(a1) * r, 0.0F, (float) Math.sin(a1) * r);
            Vector3f p2 = new Vector3f(c).add((float) Math.cos(a2) * r, 0.0F, (float) Math.sin(a2) * r);
            flatQuad(out, m, p1, p2, 0.22F, 1.0F, 0.85F, 0.3F, 0.8F * fade);
            flatQuad(out, m, p1, p2, 0.08F, 1.0F, 1.0F, 0.9F, fade);
        }
        ring(out, m, c, r, 0.18F, 1.0F, 0.85F, 0.3F, 0.7F * fade);
        // A rising sheet of light off the circle.
        float h = 1.0F + 5.0F * k;
        for (int i = 0; i < 32; i++) {
            double a1 = i * Math.PI * 2.0D / 32.0D;
            double a2 = (i + 1) * Math.PI * 2.0D / 32.0D;
            Vector3f p1 = new Vector3f(c).add((float) Math.cos(a1) * r, 0.0F, (float) Math.sin(a1) * r);
            Vector3f p2 = new Vector3f(c).add((float) Math.cos(a2) * r, 0.0F, (float) Math.sin(a2) * r);
            quad(out, m,
                    vx(p1, 1.0F, 0.85F, 0.35F, 0.45F * fade),
                    vx(p2, 1.0F, 0.85F, 0.35F, 0.45F * fade),
                    vx(new Vector3f(p2).add(0.0F, h, 0.0F), 1.0F, 0.9F, 0.5F, 0.0F),
                    vx(new Vector3f(p1).add(0.0F, h, 0.0F), 1.0F, 0.9F, 0.5F, 0.0F));
        }
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    private static void ring(VertexConsumer out, Matrix4f m, Vector3f c, float r, float w, float cr, float cg, float cb, float a) {
        int n = 32;
        for (int i = 0; i < n; i++) {
            double a1 = i * Math.PI * 2.0D / n;
            double a2 = (i + 1) * Math.PI * 2.0D / n;
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            float c2 = (float) Math.cos(a2);
            float s2 = (float) Math.sin(a2);
            quad(out, m,
                    vx(new Vector3f(c).add(c1 * (r - w), 0.0F, s1 * (r - w)), cr, cg, cb, a),
                    vx(new Vector3f(c).add(c2 * (r - w), 0.0F, s2 * (r - w)), cr, cg, cb, a),
                    vx(new Vector3f(c).add(c2 * (r + w), 0.0F, s2 * (r + w)), cr, cg, cb, a),
                    vx(new Vector3f(c).add(c1 * (r + w), 0.0F, s1 * (r + w)), cr, cg, cb, a));
        }
    }

    /** A strip lying flat from a to b, half-width w. */
    private static void flatQuad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float r, float g, float bl, float al) {
        Vector3f d = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(-d.z, 0.0F, d.x);
        if (side.lengthSquared() < 1.0E-6F) {
            side.set(1.0F, 0.0F, 0.0F);
        }
        side.normalize().mul(w);
        quad(out, m,
                vx(new Vector3f(a).sub(side), r, g, bl, al),
                vx(new Vector3f(a).add(side), r, g, bl, al),
                vx(new Vector3f(b).add(side), r, g, bl, al),
                vx(new Vector3f(b).sub(side), r, g, bl, al));
    }

    /** A strip standing up from a to b, half-height w, fading to the top and bottom edges. */
    private static void uprightQuad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float r, float g, float bl, float al) {
        Vector3f up = new Vector3f(0.0F, w, 0.0F);
        quad(out, m,
                vx(a, r, g, bl, al),
                vx(b, r, g, bl, al),
                vx(new Vector3f(b).add(up), r, g, bl, 0.0F),
                vx(new Vector3f(a).add(up), r, g, bl, 0.0F));
        quad(out, m,
                vx(new Vector3f(a).sub(up), r, g, bl, 0.0F),
                vx(new Vector3f(b).sub(up), r, g, bl, 0.0F),
                vx(b, r, g, bl, al),
                vx(a, r, g, bl, al));
    }

    private record Vx(Vector3f p, float r, float g, float b, float a) {
    }

    private static Vx vx(Vector3f p, float r, float g, float b, float a) {
        return new Vx(p, r, g, b, a);
    }

    /** Both windings, so it shows from either side. */
    private static void quad(VertexConsumer out, Matrix4f m, Vx v0, Vx v1, Vx v2, Vx v3) {
        Vx[] q = {v0, v1, v2, v3, v3, v2, v1, v0};
        for (Vx v : q) {
            out.m_252986_(m, v.p.x, v.p.y, v.p.z).m_85950_(v.r, v.g, v.b, v.a).m_5752_();
        }
    }
}
