package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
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
 * Saiken's Acid Flood on screen (AcidFlood): a breaking wave of acid slime (vanilla slime block texture, tinted acid green,
 * see-through) swept round the cone's arc at the front's radius, back slope up to a crest and a lip curling forward,
 * tapering at the cone's edges; a thin acid film over the melted channel behind it. Rises during the gathering, rolls
 * out with the server's numbers (AcidFlood.START/SPEED/RANGE), then slumps forward and fades (the crash).
 *
 * SRG names: m_91258_ getTextureAtlas, f_39692_ BLOCK_ATLAS, m_118409_..m_118412_ sprite U0/U1/V0/V1, m_110473_ entityTranslucent.
 */
final class AcidFloodClient {
    private static final ResourceLocation SLIME = new ResourceLocation("minecraft", "block/slime_block");
    /** The wave's cross-section: (offset from the front's radius, height), back to lip. */
    private static final float[][] PROFILE = {{-6.0F, 0.0F}, {-3.5F, 2.4F}, {-1.4F, 4.8F}, {0.2F, 6.4F}, {1.6F, 6.2F}, {2.4F, 5.0F},
            {2.5F, 3.6F}};
    private static final float STEP = (float) Math.toRadians(3.0D);
    private static final int LIGHT = 12 << 4 | 15 << 20;

    private record Flood(double x, double y, double z, float dir, double start, int life) {
    }

    private static final List<Flood> FLOODS = new ArrayList<>();

    private AcidFloodClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, AcidFloodClient::onRender);
    }

    static void add(double x, double y, double z, float dir, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            FLOODS.add(new Flood(x, y, z, dir, mc.f_91073_.m_46467_(), ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FLOODS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FLOODS.clear();
            return;
        }
        TextureAtlasSprite slime = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(SLIME);
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(InventoryMenu.f_39692_);
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        try {
            for (Iterator<Flood> it = FLOODS.iterator(); it.hasNext(); ) {
                Flood f = it.next();
                float age = EffectTime.age(f.start, now);
                if (age > f.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                stack.m_85836_();
                try {
                    stack.m_85837_(f.x - cam.f_82479_, f.y - cam.f_82480_, f.z - cam.f_82481_);
                    draw(buffers.m_6299_(type), stack.m_85850_().m_252922_(), stack.m_85850_().m_252943_(), slime, f, age);
                } finally {
                    stack.m_85849_();
                }
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite s, Flood f, float age) {
        float rolling = age - AcidFlood.FORM_TICKS;
        float travel = (float) ((AcidFlood.RANGE - AcidFlood.START) / AcidFlood.SPEED);
        float r;
        float height;
        float slump = 0.0F;
        float alpha = 0.78F;
        if (rolling < 0.0F) {
            // Gathering: the wave rises at the start.
            r = (float) AcidFlood.START;
            height = Math.max(0.0F, age / AcidFlood.FORM_TICKS);
        } else if (rolling < travel) {
            r = (float) (AcidFlood.START + AcidFlood.SPEED * rolling);
            height = 1.0F;
        } else {
            float k = Math.min(1.0F, (rolling - travel) / AcidFlood.CRASH_TICKS);
            r = (float) AcidFlood.RANGE;
            height = 1.0F - k;
            slump = 3.0F * k;
            alpha *= 1.0F - k * 0.8F;
        }
        float u0 = s.m_118409_();
        float u1 = s.m_118410_();
        float v0 = s.m_118411_();
        float v1 = s.m_118412_();
        float half = (float) AcidFlood.HALF_ANGLE;
        // The film over the melted channel behind the front.
        float floor = (float) (Math.floor(f.y) - 2.0D + 0.05D - f.y);
        float filmAlpha = 0.4F * Math.min(1.0F, alpha / 0.78F);
        for (float a = -half; a < half - 1.0E-4F; a += STEP) {
            float b = Math.min(half, a + STEP);
            float aa = f.dir + a;
            float bb = f.dir + b;
            if (rolling > 0.0F) {
                float rf = Math.max((float) AcidFlood.START, r - 4.0F);
                quad(out, pose, normal, aa, bb, (float) AcidFlood.START, floor, rf, floor, u0, u1, v0, v1, 0.45F, 0.85F, 0.2F, filmAlpha);
            }
            // Taper toward the cone's edges.
            float ea = (float) Math.sin(Math.PI * (a + half) / (2.0F * half));
            float eb = (float) Math.sin(Math.PI * (b + half) / (2.0F * half));
            ea = (float) Math.sqrt(Math.max(0.0F, ea));
            eb = (float) Math.sqrt(Math.max(0.0F, eb));
            for (int i = 0; i < PROFILE.length - 1; i++) {
                float ra = r + PROFILE[i][0] + slump;
                float rb = r + PROFILE[i + 1][0] + slump;
                float ha = PROFILE[i][1] * height;
                float hb = PROFILE[i + 1][1] * height;
                // Pale foam on the lip, deep acid lower down.
                float light = i >= 3 ? 1.0F : 0.75F;
                wave(out, pose, normal, aa, bb, ra, ha, rb, hb, ea, eb, u0, u1, v0, v1, 0.55F * light, 1.0F * light, 0.3F * light, alpha);
            }
        }
    }

    /** One quad of the wave between two angles: from (ra, ha) to (rb, hb) in the profile, heights scaled by the edge taper. */
    private static void wave(VertexConsumer out, Matrix4f pose, Matrix3f normal, float aa, float bb, float ra, float ha, float rb, float hb,
                             float ea, float eb, float u0, float u1, float v0, float v1, float red, float green, float blue, float alpha) {
        vertex(out, pose, normal, aa, ra, ha * ea, u0, v1, red, green, blue, alpha);
        vertex(out, pose, normal, bb, ra, ha * eb, u1, v1, red, green, blue, alpha);
        vertex(out, pose, normal, bb, rb, hb * eb, u1, v0, red, green, blue, alpha);
        vertex(out, pose, normal, aa, rb, hb * ea, u0, v0, red, green, blue, alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Matrix3f normal, float aa, float bb, float ra, float ya, float rb, float yb,
                             float u0, float u1, float v0, float v1, float red, float green, float blue, float alpha) {
        vertex(out, pose, normal, aa, ra, ya, u0, v1, red, green, blue, alpha);
        vertex(out, pose, normal, bb, ra, ya, u1, v1, red, green, blue, alpha);
        vertex(out, pose, normal, bb, rb, yb, u1, v0, red, green, blue, alpha);
        vertex(out, pose, normal, aa, rb, yb, u0, v0, red, green, blue, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float a, float rad, float y, float u, float v, float red,
                               float green, float blue, float alpha) {
        float cx = (float) Math.cos(a);
        float cz = (float) Math.sin(a);
        out.m_252986_(pose, cx * rad, y, cz * rad).m_85950_(red, green, blue, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_)
                .m_85969_(LIGHT).m_252939_(normal, cx, 0.3F, cz).m_5752_();
    }
}
