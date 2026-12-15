package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.renderer.RenderChidori;
import net.narutomod.entity.EntityChidori;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * The Chidori remade, how it looks (the user asked for a Chidori rework after the Rasengan one; its gameplay, the charged
 * run, impale, bleed and clash, they already liked): drawn by us at the hand instead of ShinobiCraft's lightning-arc
 * particles (patched out of EntityChidori$EC's tick: tools/patches/NoChidoriArcsPatch.java):
 * - a white-hot core with a blue glow;
 * - BOLTS jagged, branching bolts crackling out of the hand, re-drawn every other tick so they flicker, each a wide soft
 *   glow round a thin bright line, turned to face the camera;
 * - the Six Paths / Curse Mark Chidori (STYLE_BLACK: tagged by ChidoriAssist, or ShinobiCraft's own Rinne Sharingan one)
 *   in black lightning with a purple glow round a white core.
 * Bolts for the hits are drawn here too (NinjaNet.ChidoriBolt: strike burst, impale crackle, Six Paths slash).
 * ChidoriLook.Renderer replaces ShinobiCraft's renderer (registered after it) and keeps its arm pose and hand placement.
 *
 * SRG names: m_7392_ render, m_20318_ getPosition, m_7770_ getCustomName, f_19797_ tickCount, m_19879_ getId,
 * m_91296_ getFrameTime, f_91063_ gameRenderer, m_109153_ getMainCamera, m_90583_ getPosition, m_110502_ lightning,
 * m_269166_ debugQuads, m_252986_ vertex, m_85950_ color, m_5752_ endVertex.
 */
final class ChidoriLook {
    static final int STYLE_BLUE = 0;
    static final int STYLE_BLACK = 1;
    /** A dense ball of short, fine bolts round the hand (the first try: 9 long chunky ones, "not a big fan"). */
    private static final int BOLTS = 18;

    private record Bolt(Vec3 from, Vec3 to, int style, long start, int life, int seed) {
    }

    private static final List<Bolt> FX = new ArrayList<>();

    private ChidoriLook() {
    }

    /** ShinobiCraft's Chidori renderer (arm pose, hand placement) with our lightning drawn at the hand. */
    static final class Renderer extends RenderChidori<EntityChidori.EC> {
        Renderer(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void m_7392_(EntityChidori.EC c, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            super.m_7392_(c, yaw, partial, pose, buffers, light);
            // Drawn later this frame, straight at the hand (handPos is set by the line above, in world space). Drawing it
            // here, offset from the entity, left the lightning behind you while running: the entity trails your hand.
            HELD.add(c);
        }
    }

    private static final java.util.Set<EntityChidori.EC> HELD = new java.util.LinkedHashSet<>();

    static int style(EntityChidori.EC c) {
        Component name = c.m_7770_();
        if (name != null && name.getString().startsWith(ChidoriAssist.BLACK_TAG)) {
            return STYLE_BLACK;
        }
        try {
            return c.is6PathMode() ? STYLE_BLACK : STYLE_BLUE;
        } catch (RuntimeException ex) {
            return STYLE_BLUE;
        }
    }

    /** How charged (0-1) the Six Paths Chidori is: the number after BLACK_TAG + ":" (ChidoriAssist.blackLook). */
    private static float charge(EntityChidori.EC c) {
        Component name = c.m_7770_();
        if (name == null) {
            return 0.0F;
        }
        String s = name.getString();
        int i = s.lastIndexOf(':');
        if (!s.startsWith(ChidoriAssist.BLACK_TAG + ":") || i < 0) {
            return 0.0F;
        }
        try {
            return Integer.parseInt(s.substring(i + 1)) / 100.0F;
        } catch (NumberFormatException ex) {
            return 0.0F;
        }
    }

    private static void draw(EntityChidori.EC c, Matrix4f m, MultiBufferSource buffers, Vec3 hand, Vec3 cam, int style) {
        float t = c.f_19797_ + Minecraft.m_91087_().m_91296_();
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        Vector3f h = v(hand);
        Vector3f eye = v(cam);
        boolean black = style == STYLE_BLACK;
        // The overload swelling: up to 2.2 times the size at full charge.
        float swell = 1.0F + 1.2F * charge(c);
        float pulse = (1.0F + 0.15F * (float) Math.sin(t * 2.7F)) * swell;
        sphere(glow, m, h, 0.08F * pulse, 1.0F, 1.0F, 1.0F, 0.95F);
        if (black) {
            sphere(glow, m, h, 0.16F * pulse, 0.55F, 0.2F, 0.95F, 0.3F);
        } else {
            sphere(glow, m, h, 0.18F * pulse, 0.45F, 0.7F, 1.0F, 0.35F);
        }
        Random rnd = new Random(c.m_19879_() * 7919L + (long) t);
        List<Vector3f[]> lines = new ArrayList<>();
        for (int i = 0; i < BOLTS; i++) {
            Vector3f dir = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize();
            // Mostly short, the odd longer one licking out.
            float len = (rnd.nextFloat() < 0.15F ? 0.45F + rnd.nextFloat() * 0.25F : 0.12F + rnd.nextFloat() * 0.25F) * swell;
            Vector3f from = new Vector3f(dir).mul(0.04F).add(h);
            jagged(from, new Vector3f(dir).mul(len).add(h), rnd, lines, len > 0.4F);
        }
        stroke(buffers, m, lines, eye, black, 1.0F, 0.6F * (1.0F + 0.5F * (swell - 1.0F)));
    }

    /** A jagged bolt from a to b (7 kinks, maybe a branch or two), added to `lines` as segments. */
    static void jagged(Vector3f a, Vector3f b, Random rnd, List<Vector3f[]> lines, boolean branch) {
        Vector3f d = new Vector3f(b).sub(a);
        float len = d.length();
        Vector3f prev = new Vector3f(a);
        int n = 7;
        for (int s = 1; s <= n; s++) {
            Vector3f p = new Vector3f(d).mul(s / (float) n).add(a);
            if (s < n) {
                p.add((float) rnd.nextGaussian() * len * 0.09F, (float) rnd.nextGaussian() * len * 0.09F, (float) rnd.nextGaussian() * len * 0.09F);
            }
            lines.add(new Vector3f[]{new Vector3f(prev), new Vector3f(p)});
            if (branch && s >= 2 && s <= 4 && rnd.nextFloat() < 0.35F) {
                Vector3f bd = new Vector3f(d).normalize().add((float) rnd.nextGaussian() * 0.8F, (float) rnd.nextGaussian() * 0.8F,
                        (float) rnd.nextGaussian() * 0.8F).normalize().mul(len * 0.35F);
                jagged(p, new Vector3f(p).add(bd), rnd, lines, false);
            }
            prev = p;
        }
    }

    /** Draws bolt segments: a wide soft glow, then a thin bright line (black lightning: dark line, purple glow). */
    static void stroke(MultiBufferSource buffers, Matrix4f m, List<Vector3f[]> lines, Vector3f eye, boolean black, float alpha) {
        stroke(buffers, m, lines, eye, black, alpha, 1.0F);
    }

    /** As above, widths scaled by `w` (the hand's ball is finer than the hit bolts). */
    static void stroke(MultiBufferSource buffers, Matrix4f m, List<Vector3f[]> lines, Vector3f eye, boolean black, float alpha, float w) {
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Vector3f[] l : lines) {
            if (black) {
                ribbon(glow, m, l[0], l[1], eye, 0.05F * w, 0.6F, 0.3F, 1.0F, 0.4F * alpha);
                ribbon(glow, m, l[0], l[1], eye, 0.01F * w, 0.85F, 0.7F, 1.0F, 0.8F * alpha);
            } else {
                ribbon(glow, m, l[0], l[1], eye, 0.05F * w, 0.4F, 0.6F, 1.0F, 0.35F * alpha);
                ribbon(glow, m, l[0], l[1], eye, 0.012F * w, 0.95F, 0.98F, 1.0F, 0.95F * alpha);
            }
        }
        if (black) {
            // Black lightning: a thin dark line down the middle of the purple, not a thick black stripe.
            VertexConsumer dark = buffers.m_6299_(RenderType.m_269166_());
            for (Vector3f[] l : lines) {
                ribbon(dark, m, l[0], l[1], eye, 0.007F * w, 0.04F, 0.0F, 0.07F, 0.9F * alpha);
            }
        }
    }

    /** A flat strip from a to b, w either side, turned to face the eye; drawn both ways round. */
    private static void ribbon(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f eye, float w, float r, float g, float bl,
                               float alpha) {
        Vector3f along = new Vector3f(b).sub(a);
        Vector3f toEye = new Vector3f(eye).sub(a);
        Vector3f side = along.cross(toEye);
        if (side.lengthSquared() < 1.0E-10F) {
            return;
        }
        side.normalize().mul(w);
        float[][] q = {{a.x - side.x, a.y - side.y, a.z - side.z}, {b.x - side.x, b.y - side.y, b.z - side.z},
                {b.x + side.x, b.y + side.y, b.z + side.z}, {a.x + side.x, a.y + side.y, a.z + side.z}};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(m, q[i][0], q[i][1], q[i][2]).m_85950_(r, g, bl, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(m, q[i][0], q[i][1], q[i][2]).m_85950_(r, g, bl, alpha).m_5752_();
        }
    }

    private static void sphere(VertexConsumer out, Matrix4f m, Vector3f c, float r, float red, float green, float blue, float alpha) {
        int stacks = 6;
        int slices = 10;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] k : corners) {
                    double polar = Math.PI * k[0] / stacks;
                    double around = Math.PI * 2.0D * k[1] / slices;
                    out.m_252986_(m, c.x + (float) (Math.sin(polar) * Math.cos(around)) * r, c.y + (float) Math.cos(polar) * r,
                            c.z + (float) (Math.sin(polar) * Math.sin(around)) * r).m_85950_(red, green, blue, alpha).m_5752_();
                }
            }
        }
    }

    private static Vector3f v(Vec3 p) {
        return new Vector3f((float) p.f_82479_, (float) p.f_82480_, (float) p.f_82481_);
    }

    // ---- Bolts for the hits (NinjaNet.ChidoriBolt) -------------------------------------------------------------------

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, ChidoriLook::onRender);
    }

    static void bolt(double x0, double y0, double z0, double x1, double y1, double z1, int style, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            FX.add(new Bolt(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), style, mc.f_91073_.m_46467_(), ticks, FX.size() * 31 + (int) x0));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || FX.isEmpty() && HELD.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            FX.clear();
            return;
        }
        long now = mc.f_91073_.m_46467_();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        Matrix4f m = stack.m_85850_().m_252922_();
        Vector3f eye = new Vector3f(0.0F, 0.0F, 0.0F);
        try {
            for (EntityChidori.EC c : HELD) {
                if (c.m_213877_()) {
                    continue;
                }
                Vec3 hand = c.handPos != null ? c.handPos : c.m_20318_(event.getPartialTick());
                draw(c, m, buffers, hand.m_82546_(cam), Vec3.f_82478_, style(c));
            }
            HELD.clear();
            for (Iterator<Bolt> it = FX.iterator(); it.hasNext(); ) {
                Bolt b = it.next();
                float age = EffectTime.age(b.start, now, event.getPartialTick());
                if (age > b.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                Random rnd = new Random(b.seed * 7919L + (long) (age / 2.0F));
                List<Vector3f[]> lines = new ArrayList<>();
                jagged(v(b.from.m_82546_(cam)), v(b.to.m_82546_(cam)), rnd, lines, true);
                stroke(buffers, m, lines, eye, b.style == STYLE_BLACK, Math.min(1.0F, (b.life - age) / 4.0F));
            }
        } finally {
            buffers.m_109912_(RenderType.m_110502_());
            buffers.m_109912_(RenderType.m_269166_());
        }
    }
}
