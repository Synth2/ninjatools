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
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Isobu's Great Water Spiral on screen: WaterSpiral.ARMS smooth ribbons of animated water (the vanilla water texture,
 * tinted) winding up a widening funnel and turning, each a deep inner sheet and a paler outer one, see-through. Same
 * shape numbers as the server (WaterSpiral), which whirls whoever is caught inside. Grows over GROW ticks, sinks and
 * fades at the end.
 *
 * SRG names: m_91258_ getTextureAtlas, f_39692_ BLOCK_ATLAS, m_118409_/m_118410_/m_118411_/m_118412_ sprite U0/U1/V0/V1,
 * m_109541_ LevelRenderer.getLightColor, m_110473_ entityTranslucent, m_91269_ renderBuffers, m_110104_ bufferSource,
 * m_109912_ endBatch, m_90583_ Camera.getPosition, m_46467_ getGameTime, m_252986_ vertex, m_85950_ color, m_7421_ uv,
 * m_86008_ overlayCoords, m_85969_ uv2, m_252939_ normal, m_5752_ endVertex.
 */
final class WaterSpiralClient {
    private static final ResourceLocation WATER = new ResourceLocation("minecraft", "block/water_still");
    /** Height of one ribbon segment, in blocks. */
    private static final float STEP = 0.5F;
    /** Sinks into the ground over this many ticks at the end. */
    private static final float SINK = 8.0F;

    private record Spiral(double x, double y, double z, long start, int life) {
    }

    private static final List<Spiral> SPIRALS = new ArrayList<>();

    private WaterSpiralClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, WaterSpiralClient::onRender);
    }

    static void add(double x, double y, double z, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            SPIRALS.add(new Spiral(x, y, z, mc.f_91073_.m_46467_(), ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SPIRALS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            SPIRALS.clear();
            return;
        }
        TextureAtlasSprite sprite = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(WATER);
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(InventoryMenu.f_39692_);
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        Iterator<Spiral> it = SPIRALS.iterator();
        while (it.hasNext()) {
            Spiral s = it.next();
            float age = EffectTime.age(s.start, now);
            if (age > s.life || age < -40.0F) {
                it.remove();
                continue;
            }
            int light = light(mc, s);
            stack.m_85836_();
            try {
                stack.m_85837_(s.x - cam.f_82479_, s.y - cam.f_82480_, s.z - cam.f_82481_);
                Matrix4f pose = stack.m_85850_().m_252922_();
                Matrix3f normal = stack.m_85850_().m_252943_();
                VertexConsumer out = buffers.m_6299_(type);
                draw(out, pose, normal, sprite, s, age, light);
            } finally {
                stack.m_85849_();
            }
        }
        buffers.m_109912_(type);
    }

    /** The light where it stands, never darker than a lit room (it's a jutsu, it should read at night). */
    private static int light(Minecraft mc, Spiral s) {
        int l = LevelRenderer.m_109541_(mc.f_91073_, BlockPos.m_274561_(s.x, s.y + 2.0D, s.z));
        int block = Math.max((l >> 4) & 0xF, 9);
        int sky = (l >> 20) & 0xF;
        return sky << 20 | block << 4;
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite sprite, Spiral s, float age, int light) {
        float grow = Math.min(1.0F, age / WaterSpiral.GROW);
        float left = s.life - age;
        float sink = left < SINK ? 1.0F - left / SINK : 0.0F;
        float height = (float) WaterSpiral.MAX_H * grow * (1.0F - sink);
        float turn = (float) (age * WaterSpiral.SPIN);
        float fade = 1.0F - sink * 0.7F;
        float u0 = sprite.m_118409_();
        float u1 = sprite.m_118410_();
        float v0 = sprite.m_118411_();
        float v1 = sprite.m_118412_();
        for (int arm = 0; arm < WaterSpiral.ARMS; arm++) {
            float armA = (float) (arm * Math.PI * 2.0D / WaterSpiral.ARMS);
            int segs = (int) Math.ceil(height / STEP);
            for (int i = 0; i < segs; i++) {
                float ya = i * STEP;
                float yb = Math.min(height, ya + STEP);
                // The texture repeats every two blocks up the ribbon.
                float va = v0 + (v1 - v0) * ((i % 4) / 4.0F);
                float vb = va + (v1 - v0) * 0.25F;
                // Inner sheet: deep blue, thicker look; outer: paler, like spray on the edge.
                sheet(out, pose, normal, ya, yb, turn + armA, 0.0F, 1.0F, u0, u1, va, vb, 0.2F, 0.45F, 0.9F, 0.78F * fade, light);
                sheet(out, pose, normal, ya, yb, turn + armA + 0.12F, 0.7F, 0.75F, u0, u1, va, vb, 0.6F, 0.82F, 1.0F, 0.42F * fade, light);
            }
        }
    }

    /** One segment of a ribbon between heights ya and yb, out at the funnel's radius (+ out), its width scaled by w. */
    private static void sheet(VertexConsumer out, Matrix4f pose, Matrix3f normal, float ya, float yb, float a0, float outR, float w,
                              float u0, float u1, float va, float vb, float r, float g, float b, float alpha, int light) {
        float ra = (float) (WaterSpiral.BASE_R + ya * WaterSpiral.FLARE) + outR;
        float rb = (float) (WaterSpiral.BASE_R + yb * WaterSpiral.FLARE) + outR;
        // Half its width round the funnel, in blocks: wider higher up.
        float ha = (1.1F + ya * 0.07F) * w;
        float hb = (1.1F + yb * 0.07F) * w;
        float aa = (float) (a0 + ya * WaterSpiral.TWIST);
        float ab = (float) (a0 + yb * WaterSpiral.TWIST);
        float daA = ha / ra;
        float daB = hb / rb;
        vertex(out, pose, normal, ra, aa - daA, ya, u0, vb, r, g, b, alpha, light);
        vertex(out, pose, normal, ra, aa + daA, ya, u1, vb, r, g, b, alpha, light);
        vertex(out, pose, normal, rb, ab + daB, yb, u1, va, r, g, b, alpha, light);
        vertex(out, pose, normal, rb, ab - daB, yb, u0, va, r, g, b, alpha, light);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float rad, float a, float y, float u, float v,
                               float r, float g, float b, float alpha, int light) {
        float x = (float) Math.cos(a) * rad;
        float z = (float) Math.sin(a) * rad;
        out.m_252986_(pose, x, y, z).m_85950_(r, g, b, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_).m_85969_(light)
                .m_252939_(normal, (float) Math.cos(a), 0.0F, (float) Math.sin(a)).m_5752_();
    }
}
