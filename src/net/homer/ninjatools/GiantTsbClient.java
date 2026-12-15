package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * Draws Kaguya's giant Truth-Seeking Ball (GiantTsb) from its every-tick NinjaNet.giantTsb updates: the dark globe with
 * the violet rim the Tailed Beast Bombs use (BijudamaLook, which the user liked), black matter streaming up from the
 * caster while it forms, the glowing contact point of a clash, the burst (shards flying off + a white flash on screen)
 * and the landing (the screen goes dark). Its hitbox entity (GiantTsb.Core) is never drawn (NoRender).
 *
 * SRG names: m_90583_ Camera.getPosition, m_85850_ last, m_252922_ pose, m_91269_ renderBuffers, m_110104_ bufferSource,
 * m_109912_ endBatch, m_269166_ debugQuads, m_110502_ lightning, m_280509_ GuiGraphics.fill, m_91268_ getWindow,
 * m_85445_/m_85446_ guiScaledWidth/Height, m_252986_ vertex, m_85950_ color, m_5752_ endVertex.
 */
final class GiantTsbClient {
    private static final class State {
        Vec3 c, o;
        float r;
        int phase, t;
        boolean clash;
        int heard;
    }

    private static final Map<Integer, State> BALLS = new HashMap<>();
    private static int ticks;
    private static Object lastLevel;

    private GiantTsbClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, e -> {
            if (e.phase == TickEvent.Phase.END) {
                ticks++;
                // Sent home (or left the world): the ball and its black screen stay behind (4.306.1).
                Object level = net.minecraft.client.Minecraft.m_91087_().f_91073_;
                if (level != lastLevel) {
                    lastLevel = level;
                    BALLS.clear();
                }
                BALLS.values().removeIf(s -> ticks - s.heard > 20);
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, GiantTsbClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, GiantTsbClient::onGui);
    }

    static void update(int id, double x, double y, double z, float r, int phase, int t, double ox, double oy, double oz, boolean clash) {
        State s = BALLS.computeIfAbsent(id, k -> new State());
        s.c = new Vec3(x, y, z);
        s.o = new Vec3(ox, oy, oz);
        s.r = r;
        s.phase = phase;
        s.t = t;
        s.clash = clash;
        s.heard = ticks;
    }

    /** The hitbox: nothing to see. */
    static final class NoRender extends EntityRenderer<GiantTsb.Core> {
        NoRender(EntityRendererProvider.Context ctx) {
            super(ctx);
        }

        @Override
        public boolean m_5523_(GiantTsb.Core e, Frustum f, double x, double y, double z) {
            return false;
        }

        @Override
        public ResourceLocation m_5478_(GiantTsb.Core e) {
            return new ResourceLocation("ninjatools", "textures/entity/tt_white.png");
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || BALLS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        float partial = event.getPartialTick();
        for (State s : BALLS.values()) {
            Vector3f c = rel(s.c, cam);
            float t = s.t + partial;
            VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
            VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
            Vector3f view = new Vector3f(c).negate();
            if (view.lengthSquared() > 1.0E-6F) {
                view.normalize();
            }
            if (s.phase == 3) {
                explosion(dark, glow, m, c, view, s.r, t, cam);
            } else if (s.phase <= 1) {
                float r = s.r;
                ParentChildClient.globe(dark, m, c, r, 0.04F, 0.0F, 0.07F, 0.95F);
                ParentChildClient.band(glow, m, c, view, r * 0.92F, r * 1.02F, 0.55F, 0.25F, 0.95F, 0.0F, 0.55F);
                ParentChildClient.band(glow, m, c, view, r * 1.02F, r * 1.35F, 0.45F, 0.2F, 0.85F, 0.35F, 0.0F);
                if (s.phase == 0) {
                    // Black matter pouring up from the caster into it.
                    Vector3f from = rel(s.o, cam).add(0.0F, 1.0F, 0.0F);
                    Vector3f bottom = new Vector3f(c).add(0.0F, -r * 0.95F, 0.0F);
                    Random rr = new Random(17L);
                    for (int i = 0; i < 14; i++) {
                        double a = rr.nextDouble() * Math.PI * 2.0D;
                        float spread = 2.0F + rr.nextFloat() * 4.0F, wob = (float) Math.sin(t * 0.3F + i) * 1.5F;
                        Vector3f mid = new Vector3f(from).lerp(bottom, 0.5F).add((float) Math.cos(a) * spread + wob, 0.0F, (float) Math.sin(a) * spread);
                        ribbon(dark, m, from, mid, 0.35F, 0.03F, 0.01F, 0.05F, 0.9F);
                        ribbon(dark, m, mid, new Vector3f(bottom).add((float) Math.cos(a) * r * 0.3F, 0.0F, (float) Math.sin(a) * r * 0.3F), 0.6F,
                                0.03F, 0.01F, 0.05F, 0.9F);
                    }
                }
                if (s.clash) {
                    Vector3f p = rel(s.o, cam);
                    float pulse = 4.0F + 1.5F * (float) Math.sin(t * 1.3F);
                    ParentChildClient.globe(glow, m, p, pulse, 1.0F, 0.85F, 0.55F, 0.9F);
                    ParentChildClient.band(glow, m, p, view, pulse, pulse * 3.0F, 1.0F, 0.7F, 0.3F, 0.6F, 0.0F);
                }
            } else if (s.phase == 2) {
                // Burst: the globe breaks into black shards flying off, fading; the rim flares.
                float k = Math.min(1.0F, t / 40.0F);
                float shell = Math.max(0.0F, 1.0F - t / 10.0F);
                if (shell > 0.0F) {
                    ParentChildClient.globe(dark, m, c, s.r * (1.0F + 0.1F * t / 10.0F), 0.04F, 0.0F, 0.07F, 0.95F * shell);
                }
                ParentChildClient.band(glow, m, c, view, s.r * (0.9F + k), s.r * (1.3F + 1.5F * k), 0.9F, 0.8F, 1.0F, 0.7F * (1.0F - k), 0.0F);
                Random rr = new Random(23L);
                for (int i = 0; i < 260; i++) {
                    Vector3f n = new Vector3f((float) rr.nextGaussian(), (float) rr.nextGaussian(), (float) rr.nextGaussian()).normalize();
                    float speed = 1.5F + rr.nextFloat() * 3.0F, size = 3.0F + rr.nextFloat() * 8.0F;
                    Vector3f p = new Vector3f(c).add(new Vector3f(n).mul(s.r + speed * t)).add(0.0F, -0.02F * t * t, 0.0F);
                    Vector3f u = new Vector3f(n).cross(new Vector3f(0, 1, 0));
                    if (u.lengthSquared() < 1.0E-4F) {
                        u.set(1, 0, 0);
                    }
                    u.normalize().mul(size * (1.0F - k * 0.6F));
                    Vector3f v = new Vector3f(n).cross(u).normalize().mul(size * (1.0F - k * 0.6F));
                    quad(dark, m, new Vector3f(p).add(u), new Vector3f(p).sub(u).add(v), new Vector3f(p).sub(v), new Vector3f(p).sub(v), 0.03F, 0.01F,
                            0.05F, 0.95F * (1.0F - k));
                }
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        buffers.m_109912_(RenderType.m_110502_());
    }

    /** A white flash as it bursts; dark as it lands. */
    private static void onGui(RenderGuiEvent.Post event) {
        if (BALLS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        float white = 0.0F, black = 0.0F;
        for (State s : BALLS.values()) {
            if (s.phase == 2 && s.t < 12) {
                white = Math.max(white, 0.75F * (1.0F - s.t / 12.0F));
            } else if (s.phase == 3) {
                if (s.t < 8) {
                    white = Math.max(white, 0.9F * (1.0F - s.t / 8.0F));
                }
                int fadeFrom = GiantTsb.LAND_END - GiantTsb.FADE_OUT;
                if (s.t > fadeFrom) {
                    black = Math.max(black, Math.min(1.0F, (s.t - fadeFrom) / (float) GiantTsb.FADE_OUT));
                }
            }
        }
        int w = mc.m_91268_().m_85445_(), h = mc.m_91268_().m_85446_();
        if (white > 0.0F) {
            event.getGuiGraphics().m_280509_(0, 0, w, h, ((int) (white * 255) << 24) | 0xFFFFFF);
        }
        if (black > 0.0F) {
            event.getGuiGraphics().m_280509_(0, 0, w, h, (int) (black * 255) << 24);
        }
    }

    private static float easeOut(float k) {
        k = Math.max(0.0F, Math.min(1.0F, k));
        return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
    }

    /**
     * The landing EXPLOSION (user 2026-11-18, manga panel): a dome of light rising out of the ground - white core,
     * yellow, orange, a red rim - growing fast then holding; grey smoke streaks sliding across its face; purple-grey dust
     * clouds rolling out along the ground; dark debris thrown up. The ball itself is swallowed in the first ticks.
     * c = the ball's centre (one radius above the ground), r = its radius, t = ticks since it landed.
     */
    private static void explosion(VertexConsumer dark, VertexConsumer glow, Matrix4f m, Vector3f c, Vector3f view, float r, float t, Vec3 cam) {
        Vector3f g = new Vector3f(c).add(0.0F, -r, 0.0F);   // ground zero
        float end = GiantTsb.LAND_END;
        float fade = t < end - 45.0F ? 1.0F : Math.max(0.0F, (end - t) / 45.0F);
        // The ball, swallowed.
        if (t < 8.0F) {
            ParentChildClient.globe(dark, m, c, r * (1.0F - t / 16.0F), 0.04F, 0.0F, 0.07F, 0.95F * (1.0F - t / 8.0F));
        }
        float grow = easeOut(t / 40.0F);
        float rd = r * (0.6F + 1.8F * grow);   // dome radius: 0.6 r -> 2.4 r
        // Flat, camera-facing layers like the panel (solid colour: additive light vanished on the bright sky, 4.294.0).
        Vector3f toCam = new Vector3f(-g.x, 0.0F, -g.z);
        if (toCam.lengthSquared() < 1.0E-4F) {
            toCam.set(0.0F, 0.0F, 1.0F);
        }
        toCam.normalize();
        Vector3f side = new Vector3f(toCam).cross(0.0F, 1.0F, 0.0F).normalize();
        // Night falls round it (the panel's black sky / dark ground): a dark backdrop far behind, a dark sheet on the ground.
        float dusk = Math.min(1.0F, t / 8.0F) * fade;
        Vector3f back = new Vector3f(g).add(new Vector3f(toCam).mul(-r * 4.0F));
        float bw = r * 40.0F, bh = r * 20.0F;
        quad(dark, m, new Vector3f(back).add(new Vector3f(side).mul(-bw)).add(0.0F, -r, 0.0F),
                new Vector3f(back).add(new Vector3f(side).mul(bw)).add(0.0F, -r, 0.0F),
                new Vector3f(back).add(new Vector3f(side).mul(bw)).add(0.0F, bh, 0.0F),
                new Vector3f(back).add(new Vector3f(side).mul(-bw)).add(0.0F, bh, 0.0F), 0.02F, 0.03F, 0.08F, 0.92F * dusk);
        float gy = g.y + 0.35F, gs = r * 12.0F;
        quad(dark, m, new Vector3f(g.x - gs, gy, g.z - gs), new Vector3f(g.x + gs, gy, g.z - gs), new Vector3f(g.x + gs, gy, g.z + gs),
                new Vector3f(g.x - gs, gy, g.z + gs), 0.05F, 0.06F, 0.12F, 0.7F * dusk);
        // soft red-orange halo, the dome (white middle -> orange-red edge), the white-hot core
        halfDisc(dark, m, g, side, toCam, 0.0F, rd * 1.10F, 1.0F, 0.45F, 0.10F, 0.85F * fade, 0.80F, 0.12F, 0.03F, 0.0F);
        halfDisc(dark, m, g, side, toCam, 1.0F, rd, 1.0F, 0.97F, 0.88F, fade, 0.95F, 0.38F, 0.06F, fade);
        halfDisc(dark, m, g, side, toCam, 2.0F, rd * 0.62F, 1.0F, 1.0F, 1.0F, fade, 1.0F, 0.93F, 0.62F, 0.0F);
        // Smoke streaks sliding across the face of the dome (just in front of it).
        float[][] streaks = {{0.95F, 1.5F, 0.020F}, {0.78F, 1.9F, 0.026F}, {0.60F, 1.6F, 0.022F}, {0.44F, 2.1F, 0.030F}, {0.28F, 1.7F, 0.024F}};
        float smokeIn = Math.min(1.0F, Math.max(0.0F, (t - 6.0F) / 12.0F));
        for (int i = 0; i < streaks.length; i++) {
            float h = streaks[i][0] * rd, len = streaks[i][1] * rd, th = streaks[i][2] * rd * (1.0F + 0.3F * grow);
            float slide = ((i % 2 == 0 ? 1.0F : -1.0F) * t * 0.6F + i * 37.0F) % (rd * 0.6F) - rd * 0.3F;
            Vector3f ctr = new Vector3f(g).add(new Vector3f(toCam).mul(4.0F + i * 0.3F)).add(0.0F, h, 0.0F).add(new Vector3f(side).mul(slide));
            Vector3f a = new Vector3f(ctr).add(new Vector3f(side).mul(-len * 0.5F));
            Vector3f b = new Vector3f(ctr).add(new Vector3f(side).mul(len * 0.5F));
            Vector3f up = new Vector3f(0.0F, th, 0.0F);
            Vector3f ma = new Vector3f(ctr).add(new Vector3f(side).mul(-len * 0.2F)), mb = new Vector3f(ctr).add(new Vector3f(side).mul(len * 0.2F));
            float sa = 0.95F * fade * smokeIn;
            quad(dark, m, a, new Vector3f(ma).sub(up), new Vector3f(ma).add(up), a, 0.90F, 0.90F, 0.93F, sa);
            quad(dark, m, new Vector3f(ma).sub(up), new Vector3f(mb).sub(up), new Vector3f(mb).add(up), new Vector3f(ma).add(up), 0.90F, 0.90F, 0.93F, sa);
            quad(dark, m, new Vector3f(mb).sub(up), b, b, new Vector3f(mb).add(up), 0.90F, 0.90F, 0.93F, sa);
            Vector3f lo = new Vector3f(0.0F, th * 0.35F, 0.0F);
            quad(dark, m, new Vector3f(ma).sub(up).sub(lo), new Vector3f(mb).sub(up).sub(lo), new Vector3f(mb).sub(up), new Vector3f(ma).sub(up),
                    0.35F, 0.35F, 0.42F, 0.85F * fade * smokeIn);
        }
        // Dust clouds at the dome's base, either side, rolling outward a little (never toward the watcher).
        java.util.Random rr = new java.util.Random(91L);
        float roll = easeOut(t / 70.0F);
        for (int i = 0; i < 34; i++) {
            float sgn = i % 2 == 0 ? 1.0F : -1.0F;
            float size = r * (0.05F + rr.nextFloat() * 0.09F) * (0.5F + 0.7F * roll);
            float d = rd * (0.80F + rr.nextFloat() * 0.35F) + r * 0.35F * roll * rr.nextFloat();
            Vector3f p = new Vector3f(g).add(new Vector3f(side).mul(sgn * d)).add(new Vector3f(toCam).mul(6.0F + rr.nextFloat() * 14.0F))
                    .add(0.0F, size * (0.4F + rr.nextFloat() * 0.6F), 0.0F);
            float shade = 0.58F + rr.nextFloat() * 0.14F;
            ParentChildClient.globe(dark, m, p, size, shade, shade * 0.92F, shade * 1.28F, 0.95F * fade * Math.min(1.0F, t / 6.0F));
        }
        // The jagged black ground line and debris at the base (the panel's ink).
        for (int i = 0; i < 90; i++) {
            float x = (rr.nextFloat() * 2.0F - 1.0F) * rd * 1.05F;
            float hgt = r * (0.01F + rr.nextFloat() * 0.05F) * (1.0F - Math.abs(x) / (rd * 1.1F));
            float w = r * (0.01F + rr.nextFloat() * 0.025F);
            float lift = i < 14 ? r * (0.003F + rr.nextFloat() * 0.006F) * t : 0.0F;
            Vector3f base = new Vector3f(g).add(new Vector3f(side).mul(x)).add(new Vector3f(toCam).mul(5.0F)).add(0.0F, lift, 0.0F);
            Vector3f l = new Vector3f(base).add(new Vector3f(side).mul(-w));
            Vector3f rgt = new Vector3f(base).add(new Vector3f(side).mul(w));
            Vector3f top = new Vector3f(base).add(0.0F, hgt + (i < 14 ? w : 0.0F), 0.0F);
            quad(dark, m, l, rgt, top, top, 0.06F, 0.04F, 0.05F, 0.95F * fade);
        }
    }

    /**
     * A flat half-disc standing on g, facing the camera (in the plane of `side` and up), pushed `forward` blocks toward
     * the camera; colour goes from (cr,cg,cb,ca) in the middle to (er,eg,eb,ea) at the edge. Drawn both ways round.
     */
    private static void halfDisc(VertexConsumer out, Matrix4f m, Vector3f g, Vector3f side, Vector3f toCam, float forward, float r,
                                 float cr, float cg, float cb, float ca, float er, float eg, float eb, float ea) {
        Vector3f o = new Vector3f(g).add(new Vector3f(toCam).mul(forward));
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * i / seg, a1 = Math.PI * (i + 1) / seg;
            Vector3f p0 = new Vector3f(o).add(new Vector3f(side).mul((float) Math.cos(a0) * r)).add(0.0F, (float) Math.sin(a0) * r, 0.0F);
            Vector3f p1 = new Vector3f(o).add(new Vector3f(side).mul((float) Math.cos(a1) * r)).add(0.0F, (float) Math.sin(a1) * r, 0.0F);
            Vector3f[] q = {o, p0, p1, o};
            float[][] col = {{cr, cg, cb, ca}, {er, eg, eb, ea}, {er, eg, eb, ea}, {cr, cg, cb, ca}};
            for (int k = 0; k < 4; k++) {
                out.m_252986_(m, q[k].x, q[k].y, q[k].z).m_85950_(col[k][0], col[k][1], col[k][2], col[k][3]).m_5752_();
            }
            for (int k = 3; k >= 0; k--) {
                out.m_252986_(m, q[k].x, q[k].y, q[k].z).m_85950_(col[k][0], col[k][1], col[k][2], col[k][3]).m_5752_();
            }
        }
    }

    /** The upper half of a sphere round g (ground level), both faces. */
    private static void hemisphere(VertexConsumer out, Matrix4f m, Vector3f g, float r, float red, float green, float blue, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        int stacks = 10, slices = 28;
        for (int i = 0; i < stacks; i++) {
            double p0 = Math.PI * 0.5D * i / stacks, p1 = Math.PI * 0.5D * (i + 1) / stacks;
            for (int j = 0; j < slices; j++) {
                double a0 = Math.PI * 2.0D * j / slices, a1 = Math.PI * 2.0D * (j + 1) / slices;
                quad(out, m, hp(g, r, p0, a0), hp(g, r, p1, a0), hp(g, r, p1, a1), hp(g, r, p0, a1), red, green, blue, alpha);
            }
        }
    }

    private static Vector3f hp(Vector3f g, float r, double polar, double around) {
        return new Vector3f(g.x + (float) (Math.sin(polar) * Math.cos(around)) * r, g.y + (float) Math.cos(polar) * r,
                g.z + (float) (Math.sin(polar) * Math.sin(around)) * r);
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    /** A flat strip from a to b, w either side, turned to face the camera (at the origin); drawn both ways round. */
    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float alpha) {
        Vector3f along = new Vector3f(b).sub(a);
        Vector3f side = new Vector3f(along).cross(new Vector3f(a).negate());
        if (side.lengthSquared() < 1.0E-10F) {
            return;
        }
        side.normalize().mul(w);
        quad(out, m, new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side), red, green, blue, alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float red, float green, float blue,
                             float alpha) {
        Vector3f[] q = {a, b, c, d};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }
}
