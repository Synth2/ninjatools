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
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The Gunbai Tornado on screen, drawn like Isobu's Water Spiral (WaterSpiralClient): see-through ribbons winding up the
 * funnel (GunbaiTornado's height and radius), spinning. Wind: pale streaks (textures/entity/wind_streaks.png,
 * tools/wind_streaks.py), an inner tight layer and an outer looser one turning a little slower. Fire: the vanilla
 * animated fire texture in orange and red, glowing. The server sends where each tornado is every tick (NinjaNet.Tornado);
 * one that stops being sent fades out.
 *
 * SRG names: m_91258_ getTextureAtlas, f_39692_ BLOCK_ATLAS, m_118409_/m_118410_/m_118411_/m_118412_ sprite U0/U1/V0/V1,
 * m_109541_ getLightColor, m_110473_ entityTranslucent, m_234338_ entityTranslucentEmissive, m_91269_ renderBuffers,
 * m_110104_ bufferSource, m_109912_ endBatch, m_90583_ Camera.getPosition, m_252986_ vertex, m_85950_ color, m_7421_ uv,
 * m_86008_ overlayCoords, m_85969_ uv2, m_252939_ normal, m_5752_ endVertex.
 */
final class TornadoClient {
    private static final ResourceLocation WIND = new ResourceLocation("ninjatools", "textures/entity/wind_streaks.png");
    private static final ResourceLocation FIRE = new ResourceLocation("minecraft", "block/fire_0");
    private static final float STEP = 0.75F;
    /** Ticks it takes to fade in and out. */
    private static final float FADE = 10.0F;
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final class Tornado {
        double x, y, z, px, py, pz;
        float scale;
        boolean fire;
        int age;
        /** Ticks since the server last said where it is; past 2 it's fading out. */
        int since;
    }

    private static final Map<Integer, Tornado> TORNADOES = new HashMap<>();

    private TornadoClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, TornadoClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(TornadoClient::onClientTick);
    }

    /** From the server, every tick while it lasts. */
    static void update(int id, double x, double y, double z, float scale, boolean fire) {
        Tornado t = TORNADOES.get(id);
        if (t == null) {
            t = new Tornado();
            t.px = x;
            t.py = y;
            t.pz = z;
            t.x = x;
            t.y = y;
            t.z = z;
            TORNADOES.put(id, t);
        }
        t.scale = scale;
        t.fire = fire;
        t.since = 0;
        t.px = t.x;
        t.py = t.y;
        t.pz = t.z;
        t.x = x;
        t.y = y;
        t.z = z;
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TORNADOES.isEmpty()) {
            return;
        }
        if (Minecraft.m_91087_().f_91073_ == null) {
            TORNADOES.clear();
            return;
        }
        for (Iterator<Tornado> it = TORNADOES.values().iterator(); it.hasNext(); ) {
            Tornado t = it.next();
            t.age++;
            t.since++;
            if (t.since > 2 + FADE) {
                it.remove();
            }
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || TORNADOES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        TextureAtlasSprite fire = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(FIRE);
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType windType = RenderType.m_110473_(WIND);
        RenderType fireType = RenderType.m_234338_(InventoryMenu.f_39692_);
        float partial = event.getPartialTick();
        for (Tornado t : TORNADOES.values()) {
            // Smoothly between where it was and where it is now.
            double x = t.px + (t.x - t.px) * partial;
            double y = t.py + (t.y - t.py) * partial;
            double z = t.pz + (t.z - t.pz) * partial;
            float age = t.age + partial;
            float fade = Math.min(1.0F, age / FADE) * (t.since <= 2 ? 1.0F : Math.max(0.0F, 1.0F - (t.since - 2 + partial) / FADE));
            if (fade <= 0.0F) {
                continue;
            }
            stack.m_85836_();
            try {
                stack.m_85837_(x - cam.f_82479_, y - cam.f_82480_, z - cam.f_82481_);
                Matrix4f pose = stack.m_85850_().m_252922_();
                Matrix3f normal = stack.m_85850_().m_252943_();
                if (t.fire) {
                    drawFire(buffers.m_6299_(fireType), pose, normal, fire, t, age, fade);
                } else {
                    drawWind(buffers.m_6299_(windType), pose, normal, t, age, fade, light(mc, x, y, z));
                }
            } finally {
                stack.m_85849_();
            }
        }
        buffers.m_109912_(windType);
        buffers.m_109912_(fireType);
    }

    private static int light(Minecraft mc, double x, double y, double z) {
        int l = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(x, y + 2.0D, z));
        return ((l >> 20) & 0xF) << 20 | Math.max((l >> 4) & 0xF, 8) << 4;
    }

    private static void drawWind(VertexConsumer out, Matrix4f pose, Matrix3f normal, Tornado t, float age, float fade, int light) {
        float height = (float) (GunbaiTornado.HEIGHT * t.scale) * Math.min(1.0F, age / FADE);
        float spin = age * (float) GunbaiTornado.SPIN;
        // Inner layer: tight and fast; outer: wider, looser, a little slower; streaks scroll round with the spin.
        layer(out, pose, normal, t, height, spin, 0.75F, 0.55F, 4, 1.0F, 0.0F, 1.0F, 0.0F, 1.0F, age * 0.06F,
                0.88F, 0.92F, 0.96F, 0.55F * fade, light);
        layer(out, pose, normal, t, height, spin * 0.8F + 0.5F, 1.05F, 0.4F, 3, 1.4F, 0.0F, 1.0F, 0.0F, 1.0F, age * 0.04F,
                0.95F, 0.97F, 1.0F, 0.35F * fade, light);
    }

    private static void drawFire(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite s, Tornado t, float age, float fade) {
        float height = (float) (GunbaiTornado.HEIGHT * t.scale);
        float spin = age * (float) GunbaiTornado.SPIN;
        layer(out, pose, normal, t, height, spin, 0.7F, 0.5F, 5, 1.0F, s.m_118409_(), s.m_118410_(), s.m_118411_(), s.m_118412_(), 0.0F,
                1.0F, 0.75F, 0.3F, 0.85F * fade, FULL_BRIGHT);
        layer(out, pose, normal, t, height, spin * 0.8F + 0.6F, 1.05F, 0.35F, 4, 1.5F, s.m_118409_(), s.m_118410_(), s.m_118411_(),
                s.m_118412_(), 0.0F, 1.0F, 0.35F, 0.1F, 0.6F * fade, FULL_BRIGHT);
    }

    /**
     * One layer: `arms` ribbons winding up at `twist` radians a block, out at `rMul` of the funnel's radius, each `width`
     * blocks wide (more higher up). UVs inside u0..u1/v0..v1; `scroll` slides the wind streaks round.
     */
    private static void layer(VertexConsumer out, Matrix4f pose, Matrix3f normal, Tornado t, float height, float spin, float rMul,
                              float twist, int arms, float width, float u0, float u1, float v0, float v1, float scroll,
                              float r, float g, float b, float alpha, int light) {
        int segs = (int) Math.ceil(height / STEP);
        for (int arm = 0; arm < arms; arm++) {
            float a0 = spin + (float) (arm * Math.PI * 2.0D / arms);
            for (int i = 0; i < segs; i++) {
                float ya = i * STEP;
                float yb = Math.min(height, ya + STEP);
                float ra = (float) (GunbaiTornado.radius(ya, t.scale) * rMul);
                float rb = (float) (GunbaiTornado.radius(yb, t.scale) * rMul);
                float ha = (width + ya * 0.08F) * (float) t.scale;
                float hb = (width + yb * 0.08F) * (float) t.scale;
                float aa = a0 + ya * twist;
                float ab = a0 + yb * twist;
                float va = v0 + (v1 - v0) * ((i % 3) / 3.0F);
                float vb = va + (v1 - v0) / 3.0F;
                float ua = u0 + (u1 - u0) * scroll;
                float ub = ua + (u1 - u0);
                // Thin out toward the bottom tip and the very top.
                float k = Math.min(1.0F, Math.min(ya / 2.0F + 0.3F, (height - ya) / 3.0F + 0.2F));
                vertex(out, pose, normal, ra, aa - ha / ra, ya, ua, vb, r, g, b, alpha * k, light);
                vertex(out, pose, normal, ra, aa + ha / ra, ya, ub, vb, r, g, b, alpha * k, light);
                vertex(out, pose, normal, rb, ab + hb / rb, yb, ub, va, r, g, b, alpha * k, light);
                vertex(out, pose, normal, rb, ab - hb / rb, yb, ua, va, r, g, b, alpha * k, light);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float rad, float a, float y, float u, float v,
                               float r, float g, float b, float alpha, int light) {
        float x = (float) Math.cos(a) * rad;
        float z = (float) Math.sin(a) * rad;
        out.m_252986_(pose, x, y, z).m_85950_(r, g, b, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_).m_85969_(light)
                .m_252939_(normal, (float) Math.cos(a), 0.0F, (float) Math.sin(a)).m_5752_();
    }
}
