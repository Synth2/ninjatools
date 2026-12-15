package net.homer.ninjatools;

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

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * Six Paths Ultra-Big Ball Rasengan drawn (NinjaNet.UbbrFx from UltraRasengan, every tick): the Parent and Child
 * Rasengan's ball (ParentChildClient: wound chakra threads, cyan rim, white heart) at giant size, and, the user's idea
 * (2026-11-06), the nine Tailed Beast Bombs spinning round it: black balls with a violet rim and a glowing trail, each
 * on its own tilted orbit, joining one by one while it's held up.
 *   HOLD (progress = charge 0..1): the ball grows; the bombs appear one after another and start circling.
 *   FLY: the ball flying, bombs still circling, speed lines behind.
 *   GONE: removed (the impact orbs are OrbClient's, sent by the server).
 * Logs "[ninjatools/ultraball-fx]".
 *
 * SRG names: m_269166_ debugQuads, m_110502_ lightning, m_90583_ getPosition, m_46467_ getGameTime, m_91269_
 * renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_85850_ last, m_252922_ pose.
 */
final class UltraBallClient {
    static final int HOLD = 0;
    static final int FLY = 1;
    static final int GONE = 2;

    private static final int BOMBS = 9;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/ultraball-fx");

    /** Each bomb's orbit tilt, speed and phase: fixed, so the nine keep their paths. */
    private static final Quaternionf[] TILT = new Quaternionf[BOMBS];
    private static final float[] SPEED = new float[BOMBS];
    private static final float[] PHASE = new float[BOMBS];
    private static final float[] ORBIT = new float[BOMBS];

    static {
        Random r = new Random(9090L);
        for (int i = 0; i < BOMBS; i++) {
            TILT[i] = new Quaternionf().rotationY(i * 0.698F + r.nextFloat() * 0.3F).rotateX(0.35F + r.nextFloat() * 1.1F);
            SPEED[i] = (0.09F + r.nextFloat() * 0.05F) * (i % 2 == 0 ? 1.0F : -1.0F);
            PHASE[i] = i * 2.0944F + r.nextFloat();
            ORBIT[i] = 1.45F + r.nextFloat() * 0.35F;
        }
    }

    private static final class Ball {
        int phase = -1;
        Vec3 prev;
        Vec3 pos;
        float progress;
        float radius;
        double last;
    }

    private static final Map<Integer, Ball> BALLS = new HashMap<>();

    private UltraBallClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, UltraBallClient::onRender);
    }

    static void update(int id, int phase, double x, double y, double z, float progress, float radius) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        if (phase == GONE) {
            BALLS.remove(id);
            return;
        }
        Ball b = BALLS.computeIfAbsent(id, k -> new Ball());
        if (b.phase != phase) {
            LOG.info("{} drawn at {} {} {} (radius {})", phase == HOLD ? "ball held up" : "ball thrown", (int) x, (int) y, (int) z,
                    String.format("%.1f", radius));
        }
        b.phase = phase;
        b.prev = b.pos == null ? new Vec3(x, y, z) : b.pos;
        b.pos = new Vec3(x, y, z);
        b.progress = progress;
        b.radius = radius;
        b.last = mc.f_91073_.m_46467_();
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || BALLS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            BALLS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        for (Iterator<Ball> it = BALLS.values().iterator(); it.hasNext(); ) {
            Ball b = it.next();
            if (now - b.last > 10.0F || now < b.last - 40.0F) {
                it.remove();
            }
        }
        if (BALLS.isEmpty()) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer body = buffers.m_6299_(RenderType.m_269166_());
        for (Ball b : BALLS.values()) {
            Vector3f c = centre(b, partial, cam);
            float r = size(b);
            ParentChildClient.body(body, m, c, r);
            for (int i = 0; i < BOMBS; i++) {
                float shown = shown(b, i);
                if (shown > 0.0F) {
                    // The bomb itself: near black, a deep purple tint.
                    ParentChildClient.globe(body, m, bomb(c, r, i, now), r * 0.17F * shown, 0.04F, 0.0F, 0.07F, 0.92F);
                }
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Ball b : BALLS.values()) {
            Vector3f c = centre(b, partial, cam);
            float r = size(b);
            ParentChildClient.light(glow, m, c, r, now);
            for (int i = 0; i < BOMBS; i++) {
                float shown = shown(b, i);
                if (shown <= 0.0F) {
                    continue;
                }
                Vector3f p = bomb(c, r, i, now);
                Vector3f view = new Vector3f(p).negate();
                if (view.lengthSquared() < 1.0E-6F) {
                    continue;
                }
                view.normalize();
                float br = r * 0.17F * shown;
                // Violet-white rim and a soft violet halo, facing you.
                ParentChildClient.band(glow, m, p, view, br * 0.9F, br * 1.08F, 0.85F, 0.6F, 1.0F, 0.0F, 0.9F);
                ParentChildClient.band(glow, m, p, view, br * 1.08F, br * 1.9F, 0.6F, 0.25F, 0.95F, 0.45F, 0.0F);
                // A glowing trail along its orbit, behind it.
                float a = EffectTime.angle(PHASE[i] + now * SPEED[i]);
                float trailLen = 1.1F * Math.signum(SPEED[i]);
                ParentChildClient.thread(glow, m, c, TILT[i], r * ORBIT[i], br * 0.35F, a, trailLen, 0.7F, 0.4F, 1.0F, 0.55F * shown);
            }
            if (b.phase == FLY && b.prev != null) {
                Vector3f vel = new Vector3f((float) (b.pos.f_82479_ - b.prev.f_82479_), (float) (b.pos.f_82480_ - b.prev.f_82480_),
                        (float) (b.pos.f_82481_ - b.prev.f_82481_));
                ParentChildClient.streaks(glow, m, c, r, vel, now);
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    private static float size(Ball b) {
        return b.phase == HOLD ? b.radius * (0.25F + 0.75F * Math.min(1.0F, b.progress * 1.6F)) : b.radius;
    }

    /** How far bomb i has appeared (0..1): one after another over the first 70% of the charge; all there in flight. */
    private static float shown(Ball b, int i) {
        if (b.phase != HOLD) {
            return 1.0F;
        }
        float at = 0.1F + i * 0.065F;
        return Math.max(0.0F, Math.min(1.0F, (b.progress - at) / 0.08F));
    }

    private static Vector3f bomb(Vector3f c, float r, int i, double now) {
        float a = EffectTime.angle(PHASE[i] + now * SPEED[i]);
        return TILT[i].transform(new Vector3f((float) Math.cos(a), 0.0F, (float) Math.sin(a))).mul(r * ORBIT[i]).add(c);
    }

    private static Vector3f centre(Ball b, float partial, Vec3 cam) {
        float k = Math.min(1.0F, partial);
        double x = b.prev.f_82479_ + (b.pos.f_82479_ - b.prev.f_82479_) * k;
        double y = b.prev.f_82480_ + (b.pos.f_82480_ - b.prev.f_82480_) * k;
        double z = b.prev.f_82481_ + (b.pos.f_82481_ - b.prev.f_82481_) * k;
        return new Vector3f((float) (x - cam.f_82479_), (float) (y - cam.f_82480_), (float) (z - cam.f_82481_));
    }
}
