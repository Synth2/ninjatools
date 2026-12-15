package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Twin Blade Spin drawn (NinjaNet.SpinFx from TwinBladeSpin, every tick with its time), checked first in an offline
 * preview from the rider's camera (tools/preview/twin_blade_spin_preview.py):
 *   the real Perfect Susanoo drawn spinning (its render turned round its feet; the server and the rider's controls
 *   don't turn), two chakra blades (curved bands like the Mountain Cleaver's crescent) sweeping round it on opposite
 *   sides at its reach with fading afterimages, and a glowing ring where they've cut that builds up as they go round
 *   (so the whole circle shows even while the blades pass behind you), fading after.
 * Logs "[ninjatools/twinbladespin-fx]".
 *
 * SRG names: m_110502_ lightning, m_269166_ debugQuads, m_90583_ getPosition, m_46467_ getGameTime, m_19879_ getId,
 * m_85836_ pushPose, m_85845_ mulPose, m_85849_ popPose.
 */
final class TwinBladeSpinClient {
    private static final float THICK = 10.0F;
    private static final float ARC = 70.0F;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/twinbladespin-fx");

    private static final class Spin {
        int t;
        Vec3 centre;
        float yaw;
        float reach;
        int yCut;
        int susId;
        float r;
        float g;
        float b;
        double last;
    }

    private static final Map<Integer, Spin> SPINS = new HashMap<>();
    private static boolean turned;

    private TwinBladeSpinClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, TwinBladeSpinClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderLivingEvent.Pre.class, TwinBladeSpinClient::spinPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderLivingEvent.Post.class, TwinBladeSpinClient::spinPost);
    }

    static void update(int id, int t, double x, double y, double z, float yaw, float reach, int yCut, int rgb, int susId) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        Spin s = SPINS.computeIfAbsent(id, i -> {
            LOG.info("spin drawn at {} {} {} (reach {})", (int) x, (int) y, (int) z, String.format("%.1f", reach));
            return new Spin();
        });
        s.t = t;
        s.centre = new Vec3(x, y, z);
        s.yaw = yaw;
        s.reach = reach;
        s.yCut = yCut;
        s.susId = susId;
        s.r = (rgb >> 16 & 255) / 255.0F;
        s.g = (rgb >> 8 & 255) / 255.0F;
        s.b = (rgb & 255) / 255.0F;
        s.last = mc.f_91073_.m_46467_();
    }

    private static float time(Spin s) {
        return s.t + Minecraft.m_91087_().m_91296_();
    }

    /** Which spin (if any) is turning this entity right now. */
    private static Spin spinning(net.minecraft.world.entity.Entity e) {
        for (Spin s : SPINS.values()) {
            float t = time(s);
            if (s.susId == e.m_19879_() && t > TwinBladeSpin.WINDUP && t < TwinBladeSpin.WINDUP + TwinBladeSpin.SPIN) {
                return s;
            }
        }
        return null;
    }

    private static void spinPre(RenderLivingEvent.Pre<?, ?> event) {
        if (SPINS.isEmpty()) {
            return;
        }
        Spin s = spinning(event.getEntity());
        if (s != null) {
            event.getPoseStack().m_85836_();
            event.getPoseStack().m_252781_(Axis.f_252436_.m_252977_(-TwinBladeSpin.angle(time(s))));
            turned = true;
        }
    }

    private static void spinPost(RenderLivingEvent.Post<?, ?> event) {
        if (turned && spinning(event.getEntity()) != null) {
            event.getPoseStack().m_85849_();
            turned = false;
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SPINS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            SPINS.clear();
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        for (Iterator<Spin> it = SPINS.values().iterator(); it.hasNext(); ) {
            Spin s = it.next();
            if (now - s.last > 6.0F || now < s.last - 40.0F) {
                it.remove();
            }
        }
        if (SPINS.isEmpty()) {
            return;
        }
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Spin s : SPINS.values()) {
            float t = s.t + event.getPartialTick();
            float end = TwinBladeSpin.WINDUP + TwinBladeSpin.SPIN;
            if (t <= TwinBladeSpin.WINDUP) {
                // Windup: the circle they'll cut, faint and brightening.
                ring(glow, m, s, cam, 0.0F, 360.0F, 0.25F * t / TwinBladeSpin.WINDUP);
                continue;
            }
            float fade = t <= end ? 1.0F : Math.max(0.0F, 1.0F - (t - end) / TwinBladeSpin.FADE);
            float a = TwinBladeSpin.angle(Math.min(t, end));
            // The ring where they've cut (all of it after the first turn).
            ring(glow, m, s, cam, 0.0F, Math.min(360.0F, a + ARC * 0.5F), 0.7F * fade);
            if (t < end + 2.0F) {
                for (int k = 0; k < 2; k++) {
                    float base = a + k * 180.0F;
                    for (int i = 3; i >= 1; i--) {
                        blade(glow, m, s, cam, base - i * 22.0F, 0.25F * (1.0F - i / 4.0F) * fade);
                    }
                    blade(glow, m, s, cam, base, fade);
                }
            }
        }
        buffers.m_109912_(RenderType.m_110502_());
    }

    /** A point at angle a (degrees round the facing), radius r, height h above the cut. */
    private static Vector3f at(Spin s, float a, float r, float h, Vec3 cam) {
        double ang = Math.toRadians(s.yaw + a);
        return new Vector3f((float) (s.centre.f_82479_ - Math.sin(ang) * r - cam.f_82479_), (float) (s.yCut + h - cam.f_82480_),
                (float) (s.centre.f_82481_ + Math.cos(ang) * r - cam.f_82481_));
    }

    /** One blade: a curved band ARC degrees long centred on angle a, THICK tall in the middle, tapering to its ends. */
    private static void blade(VertexConsumer out, Matrix4f m, Spin s, Vec3 cam, float a, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        int seg = 16;
        float lr = 0.5F + 0.5F * s.r;
        float lg = 0.6F + 0.4F * s.g;
        for (int i = 0; i < seg; i++) {
            float l0 = -1.0F + 2.0F * i / seg;
            float l1 = -1.0F + 2.0F * (i + 1) / seg;
            float a0 = a + l0 * ARC * 0.5F;
            float a1 = a + l1 * ARC * 0.5F;
            float h0 = THICK * (1.0F - 0.75F * Math.abs(l0));
            float h1 = THICK * (1.0F - 0.75F * Math.abs(l1));
            float t0 = 1.0F - 0.6F * Math.abs(l0);
            float t1 = 1.0F - 0.6F * Math.abs(l1);
            quad(out, m, at(s, a0, s.reach, -0.2F * h0, cam), at(s, a1, s.reach, -0.2F * h1, cam), at(s, a1, s.reach, 1.3F * h1, cam),
                    at(s, a0, s.reach, 1.3F * h0, cam), s.r, s.g, s.b, 0.4F * alpha * t0, 0.4F * alpha * t1, 0.0F, 0.0F);
            quad(out, m, at(s, a0, s.reach, 0.0F, cam), at(s, a1, s.reach, 0.0F, cam), at(s, a1, s.reach, 0.9F * h1, cam),
                    at(s, a0, s.reach, 0.9F * h0, cam), lr, lg, 1.0F, 0.6F * alpha * t0, 0.6F * alpha * t1, 0.2F * alpha * t1, 0.2F * alpha * t0);
            quad(out, m, at(s, a0, s.reach, 0.25F * h0, cam), at(s, a1, s.reach, 0.25F * h1, cam), at(s, a1, s.reach, 0.5F * h1, cam),
                    at(s, a0, s.reach, 0.5F * h0, cam), 1.0F, 1.0F, 1.0F, alpha * t0, alpha * t1, alpha * t1, alpha * t0);
        }
    }

    /** The cut circle from angle a0 to a1: a flat glowing band at the cut and a low wall of light on it. */
    private static void ring(VertexConsumer out, Matrix4f m, Spin s, Vec3 cam, float a0, float a1, float alpha) {
        if (alpha <= 0.01F || a1 <= a0) {
            return;
        }
        int seg = Math.max(8, (int) ((a1 - a0) / 4.0F));
        float lr = 0.5F + 0.5F * s.r;
        float lg = 0.6F + 0.4F * s.g;
        for (int i = 0; i < seg; i++) {
            float b0 = a0 + (a1 - a0) * i / seg;
            float b1 = a0 + (a1 - a0) * (i + 1) / seg;
            quad(out, m, at(s, b0, s.reach - 2.5F, 0.2F, cam), at(s, b1, s.reach - 2.5F, 0.2F, cam), at(s, b1, s.reach + 1.0F, 0.2F, cam),
                    at(s, b0, s.reach + 1.0F, 0.2F, cam), lr, lg, 1.0F, 0.0F, 0.0F, alpha, alpha);
            quad(out, m, at(s, b0, s.reach, 0.0F, cam), at(s, b1, s.reach, 0.0F, cam), at(s, b1, s.reach, 3.5F, cam), at(s, b0, s.reach, 3.5F, cam),
                    lr, lg, 1.0F, 0.7F * alpha, 0.7F * alpha, 0.0F, 0.0F);
        }
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                             float r, float g, float b, float a0, float a1, float a2, float a3) {
        vx(out, m, p0, r, g, b, a0);
        vx(out, m, p1, r, g, b, a1);
        vx(out, m, p2, r, g, b, a2);
        vx(out, m, p3, r, g, b, a3);
        vx(out, m, p3, r, g, b, a3);
        vx(out, m, p2, r, g, b, a2);
        vx(out, m, p1, r, g, b, a1);
        vx(out, m, p0, r, g, b, a0);
    }

    private static void vx(VertexConsumer out, Matrix4f m, Vector3f p, float r, float g, float b, float a) {
        out.m_252986_(m, p.x, p.y, p.z).m_85950_(r, g, b, a).m_5752_();
    }
}
