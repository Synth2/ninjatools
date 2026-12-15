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
 * Goemon on screen (Goemon), built like the Acid Flood's wave (AcidFloodClient), the user's favourite style of ult: a tall
 * breaking wave of fire swept round the cone's arc (a molten lava body, vanilla lava texture glowing, with a layer of real
 * fire licking off its face and crest), rolling out from Goemon.START to Goemon.LENGTH; behind it the oil burns: a glowing
 * lava swamp over the swept ground with fire standing on it, for Goemon.SWAMP ticks, then it dies down.
 * (The first version was loose particles: "THESE ARE THE MOST UNDERWHELMING ULT YOUVE EVER MADE".)
 */
final class GoemonClient {
    private static final ResourceLocation LAVA = new ResourceLocation("minecraft", "block/lava_still");
    private static final ResourceLocation FIRE = new ResourceLocation("minecraft", "block/fire_0");
    private static final ResourceLocation FIRE2 = new ResourceLocation("minecraft", "block/fire_1");
    /**
     * The wave's cross-section: (offset from the front's radius, height), back to lip. A tsunami of fire, about 20 tall
     * (the user, on 8: "doesnt even look like it should be fucking ultimates").
     */
    private static final float[][] PROFILE = {{-14.0F, 0.0F}, {-9.0F, 7.0F}, {-4.5F, 14.0F}, {0.0F, 19.5F}, {3.5F, 20.0F}, {5.5F, 16.0F},
            {6.0F, 10.0F}};
    private static final float STEP = (float) Math.toRadians(3.0D);
    private static final int BRIGHT = 15 << 4 | 15 << 20;

    private record Wave(double x, double y, double z, float dir, double start) {
    }

    private static final List<Wave> WAVES = new ArrayList<>();

    private GoemonClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, GoemonClient::onRender);
    }

    static void add(double x, double y, double z, float dir) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            WAVES.add(new Wave(x, y, z, dir, mc.f_91073_.m_46467_()));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || WAVES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            WAVES.clear();
            return;
        }
        TextureAtlasSprite lava = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(LAVA);
        TextureAtlasSprite fire = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(FIRE);
        TextureAtlasSprite fire2 = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(FIRE2);
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(InventoryMenu.f_39692_);
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        int life = Goemon.SPIT + Goemon.ROLL + Goemon.SWAMP;
        try {
            for (Iterator<Wave> it = WAVES.iterator(); it.hasNext(); ) {
                Wave w = it.next();
                float age = EffectTime.age(w.start, now);
                if (age > life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                stack.m_85836_();
                try {
                    stack.m_85837_(w.x - cam.f_82479_, w.y - cam.f_82480_, w.z - cam.f_82481_);
                    draw(buffers.m_6299_(type), stack.m_85850_().m_252922_(), stack.m_85850_().m_252943_(), lava, fire, fire2, w, age);
                } finally {
                    stack.m_85849_();
                }
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    /** A fixed pseudo-random 0..1 for (a, b): the same every frame, so flames stay put. */
    private static float noise(float a, float b) {
        float n = (float) Math.sin(a * 127.1F + b * 311.7F) * 43758.547F;
        return n - (float) Math.floor(n);
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite lava, TextureAtlasSprite fire,
                             TextureAtlasSprite fire2, Wave w, float age) {
        float rolling = age - Goemon.SPIT;
        float r;
        float height;
        float waveAlpha = 0.92F;
        if (rolling < 0.0F) {
            // The oil's caught: the wave rises out of the ground in front of him.
            r = (float) Goemon.START;
            height = Math.max(0.0F, (age - Goemon.SPIT + 6) / 6.0F);
        } else if (rolling < Goemon.ROLL) {
            r = (float) (Goemon.START + (Goemon.LENGTH - Goemon.START) * rolling / Goemon.ROLL);
            height = 1.0F;
        } else {
            // At the end it falls over onto them and burns down into the swamp.
            float k = Math.min(1.0F, (rolling - Goemon.ROLL) / 10.0F);
            r = (float) Goemon.LENGTH + 2.5F * k;
            height = 1.0F - k;
            waveAlpha *= 1.0F - k;
        }
        float half = (float) Goemon.HALF_ANGLE;
        float swampAge = rolling - Goemon.ROLL;
        float swampAlpha = rolling <= 0.0F ? 0.0F : swampAge < Goemon.SWAMP - 20 ? 0.75F : Math.max(0.0F, 0.75F * (Goemon.SWAMP - swampAge) / 20.0F);
        float swampEnd = rolling < Goemon.ROLL ? Math.max((float) Goemon.START, r - 4.0F) : (float) Goemon.LENGTH;
        float floor = 0.06F;
        float flicker = (float) Math.sin(age * 0.9F) * 0.15F;
        for (float a = -half; a < half - 1.0E-4F; a += STEP) {
            float b = Math.min(half, a + STEP);
            float aa = w.dir + a;
            float bb = w.dir + b;
            // The burning swamp behind the front: glowing molten oil, fire standing on it.
            if (swampAlpha > 0.01F && swampEnd > Goemon.START) {
                // Molten oil in patches (brighter and darker), not one flat tile.
                for (float rr = (float) Goemon.START; rr < swampEnd; rr += 4.0F) {
                    float r2 = Math.min(swampEnd, rr + 4.0F);
                    float k = noise(a, rr);
                    quad(out, pose, normal, aa, bb, rr, floor + k * 0.04F, r2, floor + k * 0.04F, lava, 1.0F, 0.35F + 0.35F * k, 0.08F + 0.15F * k,
                            swampAlpha * (0.6F + 0.4F * k));
                }
                // A sea of fire: flames at scattered spots and heights, leaning every which way.
                for (float rr = (float) Goemon.START + 1.0F; rr < swampEnd; rr += 1.6F) {
                    float k = noise(a * 3.1F, rr * 1.3F);
                    if (k < 0.45F) {
                        continue;
                    }
                    float at = rr + (noise(rr, a) - 0.5F) * 1.4F;
                    float sway = (float) Math.sin(age * 0.35F + k * 20.0F) * 0.25F;
                    float h = (1.5F + 3.5F * (k - 0.45F) / 0.55F) * (0.85F + 0.15F * (float) Math.sin(age * 0.6F + rr));
                    float spin = (noise(a, rr * 2.0F) - 0.5F) * 2.4F;
                    tilted(out, pose, normal, aa + (bb - aa) * 0.5F, at, floor, h, spin, sway, (k > 0.7F) ? fire2 : fire, swampAlpha);
                }
            }
            if (waveAlpha < 0.01F || height < 0.01F) {
                continue;
            }
            // Taper toward the cone's edges.
            float ea = (float) Math.sqrt(Math.max(0.0F, (float) Math.sin(Math.PI * (a + half) / (2.0F * half))));
            float eb = (float) Math.sqrt(Math.max(0.0F, (float) Math.sin(Math.PI * (b + half) / (2.0F * half))));
            // A ragged, uneven wave: each strip a bit taller or shorter.
            float rag = 0.8F + 0.35F * noise(a, 7.0F) + 0.08F * (float) Math.sin(age * 0.7F + a * 23.0F);
            ea *= rag;
            eb *= rag;
            for (int i = 0; i < PROFILE.length - 1; i++) {
                // Never behind him: the back slope starts at his feet while the wave is still close.
                float ra = Math.max(1.5F, r + PROFILE[i][0]);
                float rb = Math.max(1.5F, r + PROFILE[i + 1][0]);
                float ha = PROFILE[i][1] * height;
                float hb = PROFILE[i + 1][1] * height;
                // Molten body: deep red at the foot, white-hot at the crest.
                float hot = i / (float) (PROFILE.length - 2);
                wave(out, pose, normal, aa, bb, ra, ha, rb, hb, ea, eb, lava, 1.0F, 0.45F + 0.4F * hot, 0.15F + 0.35F * hot, waveAlpha);
                // Real fire licking off its face in two layers, in front of the lava.
                wave(out, pose, normal, aa, bb, ra + 0.4F, ha + flicker, rb + 0.4F, hb + 2.5F + flicker, ea, eb, fire, 1.0F, 1.0F, 1.0F, waveAlpha);
                wave(out, pose, normal, aa, bb, ra + 1.0F, ha - 1.0F, rb + 1.0F, hb + 1.0F - flicker, ea, eb, fire2, 1.0F, 0.9F, 0.8F, waveAlpha * 0.85F);
            }
            // Flames leaping off the crest.
            float crest = PROFILE[3][1] * height;
            upright(out, pose, normal, aa, bb, r + PROFILE[3][0], crest * Math.min(ea, eb), (4.0F + 4.0F * noise(a, 3.0F)) * height + flicker * 6.0F,
                    fire, 1.0F, 1.0F, 1.0F, waveAlpha);
            upright(out, pose, normal, aa, bb, r + PROFILE[4][0], PROFILE[4][1] * height * Math.min(ea, eb), (3.0F + 3.0F * noise(a, 5.0F)) * height,
                    fire2, 1.0F, 1.0F, 1.0F, waveAlpha);
        }
    }

    private static void wave(VertexConsumer out, Matrix4f pose, Matrix3f normal, float aa, float bb, float ra, float ha, float rb, float hb,
                             float ea, float eb, TextureAtlasSprite s, float red, float green, float blue, float alpha) {
        vertex(out, pose, normal, aa, ra, ha * ea, s.m_118409_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, ra, ha * eb, s.m_118410_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, rb, hb * eb, s.m_118410_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, aa, rb, hb * ea, s.m_118409_(), s.m_118411_(), red, green, blue, alpha);
    }

    /** Flat on the ground between two angles and two radii. */
    private static void quad(VertexConsumer out, Matrix4f pose, Matrix3f normal, float aa, float bb, float ra, float ya, float rb, float yb,
                             TextureAtlasSprite s, float red, float green, float blue, float alpha) {
        vertex(out, pose, normal, aa, ra, ya, s.m_118409_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, ra, ya, s.m_118410_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, rb, yb, s.m_118410_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, aa, rb, yb, s.m_118409_(), s.m_118411_(), red, green, blue, alpha);
    }

    /** A sheet of fire standing at radius r between two angles, height h from y (both sides drawn). */
    private static void upright(VertexConsumer out, Matrix4f pose, Matrix3f normal, float aa, float bb, float r, float y, float h,
                                TextureAtlasSprite s, float red, float green, float blue, float alpha) {
        vertex(out, pose, normal, aa, r, y, s.m_118409_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, r, y, s.m_118410_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, r, y + h, s.m_118410_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, aa, r, y + h, s.m_118409_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, aa, r, y + h, s.m_118409_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, r, y + h, s.m_118410_(), s.m_118411_(), red, green, blue, alpha);
        vertex(out, pose, normal, bb, r, y, s.m_118410_(), s.m_118412_(), red, green, blue, alpha);
        vertex(out, pose, normal, aa, r, y, s.m_118409_(), s.m_118412_(), red, green, blue, alpha);
    }

    /** One flame at angle a, radius r: a sheet h tall, turned by spin, leaning by sway (both sides drawn). */
    private static void tilted(VertexConsumer out, Matrix4f pose, Matrix3f normal, float a, float r, float y, float h, float spin, float sway,
                               TextureAtlasSprite s, float alpha) {
        float cx = (float) Math.cos(a) * r;
        float cz = (float) Math.sin(a) * r;
        float w = h * 0.45F;
        float dx = (float) Math.cos(a + 1.5708F + spin) * w;
        float dz = (float) Math.sin(a + 1.5708F + spin) * w;
        float lx = (float) Math.cos(a) * sway * h;
        float lz = (float) Math.sin(a) * sway * h;
        float[][] q = {{cx - dx, y, cz - dz, s.m_118409_(), s.m_118412_()}, {cx + dx, y, cz + dz, s.m_118410_(), s.m_118412_()},
                {cx + dx + lx, y + h, cz + dz + lz, s.m_118410_(), s.m_118411_()}, {cx - dx + lx, y + h, cz - dz + lz, s.m_118409_(), s.m_118411_()}};
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                float[] v = q[pass == 0 ? i : 3 - i];
                out.m_252986_(pose, v[0], v[1], v[2]).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(v[3], v[4]).m_86008_(OverlayTexture.f_118083_)
                        .m_85969_(BRIGHT).m_252939_(normal, 0.0F, 1.0F, 0.0F).m_5752_();
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float a, float rad, float y, float u, float v, float red,
                               float green, float blue, float alpha) {
        float cx = (float) Math.cos(a);
        float cz = (float) Math.sin(a);
        out.m_252986_(pose, cx * rad, y, cz * rad).m_85950_(red, green, blue, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_)
                .m_85969_(BRIGHT).m_252939_(normal, cx, 0.3F, cz).m_5752_();
    }
}
