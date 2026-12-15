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
 * Son Goku's Great Volcano eruption on screen (Volcano): a column of lava shooting up out of the crater, made of the
 * vanilla lava textures (animated, full bright) like the Water Spiral's water: a lava_still core with bulges running
 * up it, a looser lava_flow sheath, and a fountain cap spilling out and down at the top. Bursts up over GROW ticks, falls
 * back down over the last Volcano.COLLAPSE ticks.
 *
 * SRG names: m_91258_ getTextureAtlas, f_39692_ BLOCK_ATLAS, m_118409_/m_118410_/m_118411_/m_118412_ sprite U0/U1/V0/V1,
 * m_110473_ entityTranslucent, m_91269_ renderBuffers, m_110104_ bufferSource, m_109912_ endBatch, m_90583_ getPosition.
 */
final class VolcanoClient {
    private static final ResourceLocation STILL = new ResourceLocation("minecraft", "block/lava_still");
    private static final ResourceLocation FLOW = new ResourceLocation("minecraft", "block/lava_flow");
    private static final float MAX_H = 46.0F;
    private static final float GROW = 6.0F;
    private static final int AROUND = 20;
    private static final int FULL_BRIGHT = 15728880;

    private record Column(double x, double y, double z, long start, int life) {
    }

    private static final List<Column> COLUMNS = new ArrayList<>();

    /** A lava meteorite: its flight, one point a tick (x y z after each other), from when it was launched. */
    private record Meteor(float[] path, long start) {
    }

    private static final List<Meteor> METEORS = new ArrayList<>();
    private static final float BALL_R = 1.5F;
    private static final int TAIL = 8;
    private static final float TAIL_STEP = 0.8F;

    private VolcanoClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, VolcanoClient::onRender);
    }

    static void add(double x, double y, double z, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            COLUMNS.add(new Column(x, y, z, mc.f_91073_.m_46467_(), ticks));
        }
    }

    static void meteor(float[] path) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null && path.length >= 6) {
            METEORS.add(new Meteor(path, mc.f_91073_.m_46467_()));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || COLUMNS.isEmpty() && METEORS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            COLUMNS.clear();
            METEORS.clear();
            return;
        }
        TextureAtlasSprite still = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(STILL);
        TextureAtlasSprite flow = (TextureAtlasSprite) mc.m_91258_(InventoryMenu.f_39692_).apply(FLOW);
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = RenderType.m_110473_(InventoryMenu.f_39692_);
        double now = (double) mc.f_91073_.m_46467_() + event.getPartialTick();
        try {
            for (Iterator<Column> it = COLUMNS.iterator(); it.hasNext(); ) {
                Column c = it.next();
                float age = EffectTime.age(c.start, now);
                if (age > c.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                stack.m_85836_();
                try {
                    stack.m_85837_(c.x - cam.f_82479_, c.y - cam.f_82480_, c.z - cam.f_82481_);
                    draw(buffers.m_6299_(type), stack.m_85850_().m_252922_(), stack.m_85850_().m_252943_(), still, flow, c, age);
                } finally {
                    stack.m_85849_();
                }
            }
            for (Iterator<Meteor> it = METEORS.iterator(); it.hasNext(); ) {
                Meteor m = it.next();
                float age = EffectTime.age(m.start, now);
                int points = m.path.length / 3;
                if (age >= points - 1 || age < -40.0F) {
                    it.remove();
                    continue;
                }
                stack.m_85836_();
                try {
                    stack.m_85837_(-cam.f_82479_, -cam.f_82480_, -cam.f_82481_);
                    drawMeteor(buffers.m_6299_(type), stack.m_85850_().m_252922_(), stack.m_85850_().m_252943_(), still, flow, m, Math.max(0.0F, age));
                } finally {
                    stack.m_85849_();
                }
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    /** Where a meteor is `t` ticks into its flight. */
    private static float[] at(Meteor m, float t) {
        int points = m.path.length / 3;
        t = Math.max(0.0F, Math.min(points - 1.0F, t));
        int i = Math.min(points - 2, (int) Math.floor(t));
        float f = t - i;
        float[] p = m.path;
        return new float[]{p[i * 3] + (p[i * 3 + 3] - p[i * 3]) * f, p[i * 3 + 1] + (p[i * 3 + 4] - p[i * 3 + 1]) * f,
                p[i * 3 + 2] + (p[i * 3 + 5] - p[i * 3 + 2]) * f};
    }

    /** A glowing ball of lava (lava_still core, lava_flow glow round it) with a fiery tail curving back along its path. */
    private static void drawMeteor(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite still, TextureAtlasSprite flow,
                                   Meteor m, float age) {
        float[] c = at(m, age);
        ball(out, pose, normal, still, c, BALL_R, age * 0.3F, 1.0F);
        ball(out, pose, normal, flow, c, BALL_R * 1.3F, -age * 0.2F, 0.45F);
        // Tail: rings shrinking back along the path, joined up.
        float[][] ring = new float[TAIL + 1][];
        for (int j = 0; j <= TAIL; j++) {
            float t = age - j * TAIL_STEP;
            float[] p = at(m, t);
            float[] q = at(m, t - 0.5F);
            float dx = p[0] - q[0];
            float dy = p[1] - q[1];
            float dz = p[2] - q[2];
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1.0E-3F) {
                dx = 0.0F;
                dy = 1.0F;
                dz = 0.0F;
                len = 1.0F;
            }
            ring[j] = new float[]{p[0], p[1], p[2], dx / len, dy / len, dz / len, BALL_R * 1.1F * (1.0F - j / (float) TAIL)};
        }
        float u0 = flow.m_118409_();
        float u1 = flow.m_118410_();
        float v0 = flow.m_118411_();
        float v1 = flow.m_118412_();
        int around = 10;
        for (int j = 0; j < TAIL; j++) {
            float aA = 0.85F * (1.0F - j / (float) TAIL);
            float aB = 0.85F * (1.0F - (j + 1) / (float) TAIL);
            float va = v0 + (v1 - v0) * (j / (float) TAIL);
            float vb = v0 + (v1 - v0) * ((j + 1) / (float) TAIL);
            for (int k = 0; k < around; k++) {
                float a0 = (float) (k * Math.PI * 2.0D / around);
                float a1 = (float) ((k + 1) * Math.PI * 2.0D / around);
                float ua = u0 + (u1 - u0) * (k / (float) around);
                float ub = u0 + (u1 - u0) * ((k + 1) / (float) around);
                tailVertex(out, pose, normal, ring[j], a0, ua, va, aA);
                tailVertex(out, pose, normal, ring[j], a1, ub, va, aA);
                tailVertex(out, pose, normal, ring[j + 1], a1, ub, vb, aB);
                tailVertex(out, pose, normal, ring[j + 1], a0, ua, vb, aB);
            }
        }
    }

    /** A point on a tail ring (centre, direction, radius) at angle a round it. */
    private static void tailVertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float[] r, float a, float u, float v, float alpha) {
        float dx = r[3];
        float dy = r[4];
        float dz = r[5];
        // Two directions across the path.
        float ax;
        float ay;
        float az;
        if (Math.abs(dy) < 0.9F) {
            ax = -dz;
            ay = 0.0F;
            az = dx;
        } else {
            ax = 0.0F;
            ay = dz;
            az = -dy;
        }
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= al;
        ay /= al;
        az /= al;
        float bx = dy * az - dz * ay;
        float by = dz * ax - dx * az;
        float bz = dx * ay - dy * ax;
        float ca = (float) Math.cos(a);
        float sa = (float) Math.sin(a);
        float nx = ax * ca + bx * sa;
        float ny = ay * ca + by * sa;
        float nz = az * ca + bz * sa;
        out.m_252986_(pose, r[0] + nx * r[6], r[1] + ny * r[6], r[2] + nz * r[6]).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v)
                .m_86008_(OverlayTexture.f_118083_).m_85969_(FULL_BRIGHT).m_252939_(normal, nx, ny, nz).m_5752_();
    }

    private static void ball(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite s, float[] c, float r, float spin, float alpha) {
        int stacks = 8;
        int slices = 12;
        float u0 = s.m_118409_();
        float u1 = s.m_118410_();
        float v0 = s.m_118411_();
        float v1 = s.m_118412_();
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                ballVertex(out, pose, normal, c, r, i, j, stacks, slices, spin, u0, v0, alpha);
                ballVertex(out, pose, normal, c, r, i + 1, j, stacks, slices, spin, u0, v1, alpha);
                ballVertex(out, pose, normal, c, r, i + 1, j + 1, stacks, slices, spin, u1, v1, alpha);
                ballVertex(out, pose, normal, c, r, i, j + 1, stacks, slices, spin, u1, v0, alpha);
            }
        }
    }

    private static void ballVertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float[] c, float r, int stack, int slice, int stacks,
                                   int slices, float spin, float u, float v, float alpha) {
        double polar = Math.PI * stack / stacks;
        double around = spin + Math.PI * 2.0D * slice / slices;
        float nx = (float) (Math.sin(polar) * Math.cos(around));
        float ny = (float) Math.cos(polar);
        float nz = (float) (Math.sin(polar) * Math.sin(around));
        out.m_252986_(pose, c[0] + nx * r, c[1] + ny * r, c[2] + nz * r).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v)
                .m_86008_(OverlayTexture.f_118083_).m_85969_(FULL_BRIGHT).m_252939_(normal, nx, ny, nz).m_5752_();
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite still, TextureAtlasSprite flow, Column c,
                             float age) {
        float grow = Math.min(1.0F, age / GROW);
        grow = 1.0F - (1.0F - grow) * (1.0F - grow);
        float left = c.life - age;
        float fall = left < Volcano.COLLAPSE ? 1.0F - left / Volcano.COLLAPSE : 0.0F;
        float top = MAX_H * grow * (1.0F - fall * fall);
        if (top < 0.5F) {
            return;
        }
        int steps = (int) Math.ceil(top);
        float spin = age * 0.05F;
        for (int i = 0; i < steps; i++) {
            float ya = i;
            float yb = Math.min(top, i + 1.0F);
            // Core: lava_still, bulges running up it. Sheath: lava_flow, looser, turning.
            ring(out, pose, normal, still, ya, yb, radius(ya, age), radius(yb, age), 0.0F, i, age, 1.0F);
            ring(out, pose, normal, flow, ya, yb, radius(ya, age) + 0.7F, radius(yb, age) + 0.7F, spin, i, age, 0.5F);
        }
        // Fountain cap: lava spilling out over the top and falling back down round the column.
        float rTop = radius(top, age);
        float spill = 4.5F * grow * (1.0F - fall);
        if (spill > 0.3F) {
            ring(out, pose, normal, flow, top, top - spill, rTop + 0.3F, rTop * 2.6F, -spin, 0, age, 0.7F);
            ring(out, pose, normal, still, top, top + 1.2F, rTop + 0.3F, rTop * 0.4F, spin, 1, age, 0.9F);
        }
    }

    private static float radius(float y, float age) {
        return 2.6F + 0.05F * y + 0.4F * (float) Math.sin(y * 0.45F - age * 0.9F);
    }

    /** One band of a column between heights ya and yb (radii ra, rb), all the way round. */
    private static void ring(VertexConsumer out, Matrix4f pose, Matrix3f normal, TextureAtlasSprite s, float ya, float yb, float ra, float rb,
                             float turn, int band, float age, float alpha) {
        float u0 = s.m_118409_();
        float u1 = s.m_118410_();
        float v0 = s.m_118411_();
        float v1 = s.m_118412_();
        // Which quarter of the texture this band shows steps on with time, so it reads as flowing up.
        int q = Math.floorMod(band - (int) (age * 1.5F), 4);
        float va = v0 + (v1 - v0) * (q / 4.0F);
        float vb = va + (v1 - v0) * 0.25F;
        for (int j = 0; j < AROUND; j++) {
            float a0 = turn + (float) (j * Math.PI * 2.0D / AROUND);
            float a1 = turn + (float) ((j + 1) * Math.PI * 2.0D / AROUND);
            vertex(out, pose, normal, ra, a0, ya, u0, vb, alpha);
            vertex(out, pose, normal, ra, a1, ya, u1, vb, alpha);
            vertex(out, pose, normal, rb, a1, yb, u1, va, alpha);
            vertex(out, pose, normal, rb, a0, yb, u0, va, alpha);
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float rad, float a, float y, float u, float v, float alpha) {
        float cx = (float) Math.cos(a);
        float cz = (float) Math.sin(a);
        out.m_252986_(pose, cx * rad, y, cz * rad).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_)
                .m_85969_(FULL_BRIGHT).m_252939_(normal, cx, 0.0F, cz).m_5752_();
    }
}
