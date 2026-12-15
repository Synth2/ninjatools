package net.homer.ninjatools;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.HashMap;
import java.util.Map;

/**
 * Entities drawn flipped upside down and spinning (NinjaNet.EntityFlip): the Front Lotus pile driver (user 2026-11-07:
 * "would be amazing if you got flipped around"). The model turns over its middle in FLIP_IN ticks, then spins SPIN
 * degrees a tick round its own (now upside-down) axis, until the time runs out. Only the drawing turns: cameras and
 * hitboxes don't. Logs "[ninjatools/flip]".
 *
 * SRG names: m_19879_ getId, m_20206_ getBbHeight, m_46467_ getGameTime, m_91296_ getFrameTime, m_85836_ pushPose,
 * m_85837_ translate, m_252781_ mulPose, m_85849_ popPose.
 */
final class FlipClient {
    private static final float FLIP_IN = 4.0F;
    private static final float SPIN = 45.0F;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/flip");

    private record Flip(double start, double until) {
    }

    private static final Map<Integer, Flip> FLIPS = new HashMap<>();
    private static final java.util.Set<Integer> PUSHED = new java.util.HashSet<>();

    private FlipClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, RenderLivingEvent.Pre.class, FlipClient::pre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, true, RenderLivingEvent.Post.class, FlipClient::post);
    }

    static void flip(int id, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        FLIPS.put(id, new Flip(now, now + ticks));
        LOG.info("entity {} flipped for {} ticks", id, ticks);
    }

    private static void pre(RenderLivingEvent.Pre<?, ?> event) {
        if (FLIPS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FLIPS.clear();
            return;
        }
        int id = event.getEntity().m_19879_();
        Flip f = FLIPS.get(id);
        if (f == null) {
            return;
        }
        double now = (double) mc.f_91073_.m_46467_() + mc.m_91296_();
        if (now > f.until() || now < f.start() - 40.0F) {
            FLIPS.remove(id);
            return;
        }
        float t = EffectTime.age(f.start(), now);
        float half = event.getEntity().m_20206_() * 0.5F;
        event.getPoseStack().m_85836_();
        event.getPoseStack().m_85837_(0.0D, half, 0.0D);
        event.getPoseStack().m_252781_(Axis.f_252436_.m_252977_(t * SPIN));
        event.getPoseStack().m_252781_(Axis.f_252529_.m_252977_(180.0F * Math.min(1.0F, t / FLIP_IN)));
        event.getPoseStack().m_85837_(0.0D, -half, 0.0D);
        PUSHED.add(id);
    }

    private static void post(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().m_19879_())) {
            event.getPoseStack().m_85849_();
        }
    }
}
