package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Water walking on your side (WaterWalk): each tick, before you move, if you're on the water or about to go through
 * it (falling onto it, or a little under it) you're stood on its surface with your fall stopped and on the ground, so
 * you move as on land (the surface is just above the water, so the game never counts you as in it); after you move,
 * still on it, you're on the ground (the server hears it, and jumping works). Sneak dives.
 * And for everyone on water you can see: ripples spreading where they walk or stand, a splash where they land, soft
 * splashing steps. Drawn rings (translucent), not particles. Logs "[ninjatools/waterwalk]" when you land on water.
 *
 * SRG names: m_6034_ setPos, m_6853_ setOnGround, m_20184_/m_20334_ get/setDeltaMovement, m_6907_ players,
 * m_7785_ playLocalSound, m_7106_ addParticle, m_269166_ debugQuads.
 */
final class WaterWalkClient {
    private static final Logger LOG = LogManager.getLogger("ninjatools/waterwalk");
    private static final int SEGMENTS = 40;

    private record Ripple(double x, double y, double z, long start, int life, float size, boolean splash) {
    }

    private static final List<Ripple> RIPPLES = new ArrayList<>();
    /** Per player id: last x, y, z, on the surface (1/0), ticks on it. */
    private static final Map<Integer, double[]> LAST = new HashMap<>();
    private static int clock;

    private WaterWalkClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(WaterWalkClient::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(WaterWalkClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, WaterWalkClient::onRender);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        Minecraft mc = Minecraft.m_91087_();
        if (!(event.player instanceof LocalPlayer p) || p != mc.f_91074_ || !WaterWalk.walker(p) || NinjaToolsClient.isShark(p.m_20148_())) {
            return;
        }
        double x = p.m_20185_();
        double y = p.m_20186_();
        double z = p.m_20189_();
        Vec3 v = p.m_20184_();
        double s = WaterWalk.surface(p.m_9236_(), x, y, z);
        if (Double.isNaN(s)) {
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            boolean rising = v.f_82480_ > 0.1D;
            boolean near = y >= s && y - s < 0.05D;
            boolean crossing = y >= s && y + v.f_82480_ < s;
            boolean under = y < s && s - y <= WaterWalk.CATCH + Math.max(0.0D, -v.f_82480_);
            if (!rising && (near || crossing || under)) {
                if (v.f_82480_ < -0.6D) {
                    LOG.info("landed on water at {} falling {}", String.format("%.1f %.2f %.1f", x, s, z), String.format("%.2f", v.f_82480_));
                }
                p.m_6034_(x, s, z);
                p.m_20334_(v.f_82479_, 0.0D, v.f_82481_);
                p.m_6853_(true);
                p.f_19789_ = 0.0F;
            }
        } else if (Math.abs(y - s) < 0.01D && v.f_82480_ <= 0.0D) {
            // Still on it after moving: on the ground (sent to the server like this; jumping works next tick).
            p.m_6853_(true);
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        ClientLevel level = mc.f_91073_;
        if (level == null || mc.f_91074_ == null) {
            RIPPLES.clear();
            LAST.clear();
            return;
        }
        clock++;
        long now = level.m_46467_();
        Vec3 me = mc.f_91074_.m_20182_();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Player pl : level.m_6907_()) {
            if (pl.m_20182_().m_82557_(me) > 80.0D * 80.0D) {
                continue;
            }
            int id = pl.m_19879_();
            seen.add(id);
            double x = pl.m_20185_();
            double y = pl.m_20186_();
            double z = pl.m_20189_();
            boolean on = WaterWalk.walker(pl) && !NinjaToolsClient.isShark(pl.m_20148_()) && WaterWalk.onSurface(pl);
            double[] last = LAST.get(id);
            if (on) {
                double ticksOn = last != null && last[3] > 0.5D ? last[4] + 1.0D : 0.0D;
                double moved = last == null ? 0.0D : Math.hypot(x - last[0], z - last[2]);
                boolean landed = last != null && last[3] < 0.5D && last[1] - y > 0.3D;
                if (landed) {
                    double drop = last[1] - y;
                    float size = (float) Math.min(4.5D, 1.6D + drop * 1.4D);
                    RIPPLES.add(new Ripple(x, y, z, now, 30, size, true));
                    RIPPLES.add(new Ripple(x, y, z, now + 4L, 26, size * 0.6F, false));
                    for (int i = 0; i < 24; i++) {
                        double a = i * Math.PI * 2.0D / 24.0D;
                        level.m_7106_(ParticleTypes.f_123769_, x + Math.cos(a) * 0.5D, y + 0.05D, z + Math.sin(a) * 0.5D,
                                Math.cos(a) * 0.2D, 0.3D, Math.sin(a) * 0.2D);
                    }
                    level.m_7785_(x, y, z, SoundEvents.f_11917_, SoundSource.PLAYERS, (float) Math.min(1.0D, 0.35D + drop * 0.1D), 1.0F, false);
                } else if (moved > 0.08D && clock % 4 == id % 4) {
                    RIPPLES.add(new Ripple(x, y, z, now, 22, (float) Math.min(2.2D, 0.9D + moved * 2.0D), false));
                    if (clock % 8 == id % 8) {
                        level.m_7785_(x, y, z, SoundEvents.f_12279_, SoundSource.PLAYERS, 0.12F, 1.5F + level.f_46441_.m_188501_() * 0.2F, false);
                    }
                } else if (moved <= 0.08D && clock % 30 == id % 30) {
                    RIPPLES.add(new Ripple(x, y, z, now, 40, 1.1F, false));
                }
                LAST.put(id, new double[] {x, y, z, 1.0D, ticksOn});
            } else {
                LAST.put(id, new double[] {x, y, z, 0.0D, 0.0D});
            }
        }
        LAST.keySet().retainAll(seen);
        if (RIPPLES.size() > 300) {
            RIPPLES.subList(0, RIPPLES.size() - 300).clear();
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || RIPPLES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            RIPPLES.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        Matrix4f m = stack.m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        VertexConsumer out = buffers.m_6299_(RenderType.m_269166_());
        for (Iterator<Ripple> it = RIPPLES.iterator(); it.hasNext(); ) {
            Ripple r = it.next();
            float age = EffectTime.age(r.start, now, partial);
            if (age > r.life || age < -40.0F) {
                it.remove();
                continue;
            }
            if (age < 0.0F) {
                continue;
            }
            float k = age / r.life;
            float ease = 1.0F - (1.0F - k) * (1.0F - k);
            float radius = r.size * (0.15F + 0.85F * ease);
            float width = (r.splash ? 0.16F : 0.09F) * (1.0F - k * 0.6F) + 0.02F;
            float alpha = (r.splash ? 0.7F : 0.5F) * (1.0F - k);
            float cx = (float) (r.x - cam.f_82479_);
            float cy = (float) (r.y - cam.f_82480_) + 0.012F;
            float cz = (float) (r.z - cam.f_82481_);
            ring(out, m, cx, cy, cz, radius, width, 0.82F, 0.93F, 1.0F, alpha);
            if (r.splash) {
                // A brighter inner edge on a landing.
                ring(out, m, cx, cy + 0.002F, cz, radius * 0.92F, width * 0.4F, 1.0F, 1.0F, 1.0F, alpha);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
    }

    /** A flat ring on the water, fading out at both edges; both windings. */
    private static void ring(VertexConsumer out, Matrix4f m, float cx, float cy, float cz, float radius, float width,
            float r, float g, float b, float a) {
        float in = Math.max(0.0F, radius - width);
        float outR = radius + width;
        for (int i = 0; i < SEGMENTS; i++) {
            double a1 = i * Math.PI * 2.0D / SEGMENTS;
            double a2 = (i + 1) * Math.PI * 2.0D / SEGMENTS;
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            float c2 = (float) Math.cos(a2);
            float s2 = (float) Math.sin(a2);
            // Inner half: clear -> solid at the ring's line; outer half: solid -> clear.
            band(out, m, cx, cy, cz, c1, s1, c2, s2, in, radius, r, g, b, 0.0F, a);
            band(out, m, cx, cy, cz, c1, s1, c2, s2, radius, outR, r, g, b, a, 0.0F);
        }
    }

    private static void band(VertexConsumer out, Matrix4f m, float cx, float cy, float cz, float c1, float s1, float c2, float s2,
            float r1, float r2, float r, float g, float b, float a1, float a2) {
        float[][] q = {
                {cx + c1 * r1, cz + s1 * r1, a1}, {cx + c2 * r1, cz + s2 * r1, a1},
                {cx + c2 * r2, cz + s2 * r2, a2}, {cx + c1 * r2, cz + s1 * r2, a2}};
        int[] order = {0, 1, 2, 3, 3, 2, 1, 0};
        for (int i : order) {
            out.m_252986_(m, q[i][0], cy, q[i][1]).m_85950_(r, g, b, q[i][2]).m_5752_();
        }
    }
}
