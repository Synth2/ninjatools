package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.narutomod.entity.EntityRasengan;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Rasengan remade (the user's call: "everything"), how it looks: drawn in place of ShinobiCraft's ten nested shells
 * (MagnetRasenganRenderer.renderModel; its hand placement and arm pose are kept), in the same frame and size, with
 * additive light (RenderType.lightning):
 * - a white-hot core;
 * - BANDS thin chakra bands swirling round it on great circles at different tilts, each turning at its own speed, as
 *   arcs with fading tails (the spiralling lines of the anime's ball);
 * - a soft blue shell;
 * - STREAKS wind streaks whipping round the outside, wider and fainter;
 * - while it forms (FORMING ticks): chakra wisps spiralling in from all round into the palm, fading as it fills.
 * Every Rasengan but the Magnet one gets it (the ultimates' giant balls too: they're the same entity, drawn bigger).
 *
 * SRG names: m_110502_ RenderType.lightning, m_6299_ getBuffer, m_252986_ vertex(Matrix4f), m_85950_ color, m_5752_ endVertex,
 * f_19797_ tickCount, m_91296_ getFrameTime.
 */
final class RasenganLook {
    /** Sizes in ShinobiCraft's ball frame (its shells reach about 0.2). */
    private static final float CORE = 0.075F;
    private static final float SHELL = 0.165F;
    private static final int BANDS = 9;
    private static final int STREAKS = 6;
    private static final int FORMING = 24;
    private static final int SEG = 28;

    private RasenganLook() {
    }

    /** A look's colours (r, g, b each): core, its glow, the bands, the shell, the outer streaks. */
    private record Palette(float[] core, float[] glow, float[] bands, float[] shell, float shellAlpha, float[] streaks) {
    }

    private static final Palette[] PALETTES = {
            // BLUE: the plain one.
            new Palette(c(1, 1, 1), c(0.7F, 0.88F, 1), c(0.6F, 0.85F, 1), c(0.25F, 0.5F, 1), 0.22F, c(0.9F, 0.96F, 1)),
            // CLOAK: Kurama's red-orange chakra.
            new Palette(c(1, 0.95F, 0.7F), c(1, 0.6F, 0.2F), c(1, 0.45F, 0.1F), c(0.9F, 0.15F, 0.05F), 0.3F, c(1, 0.7F, 0.3F)),
            // SIX_PATHS: white-gold.
            new Palette(c(1, 1, 1), c(1, 0.95F, 0.6F), c(1, 0.8F, 0.25F), c(1, 0.75F, 0.2F), 0.2F, c(1, 1, 0.85F)),
            // SAGE: the blue ball, sage chakra's orange in the wind round it.
            new Palette(c(1, 1, 1), c(0.7F, 0.88F, 1), c(0.6F, 0.85F, 1), c(0.25F, 0.5F, 1), 0.22F, c(1, 0.6F, 0.2F)),
            // BARYON: crimson and orange.
            new Palette(c(1, 1, 0.85F), c(1, 0.5F, 0.4F), c(1, 0.25F, 0.3F), c(0.85F, 0.1F, 0.25F), 0.28F, c(1, 0.55F, 0.2F)),
    };

    private static float[] c(float r, float g, float b) {
        return new float[]{r, g, b};
    }

    static void draw(EntityRasengan.EC ball, PoseStack pose, MultiBufferSource buffers) {
        float t = ball.f_19797_ + Minecraft.m_91087_().m_91296_();
        int style = RasenganStyle.of(ball);
        Palette pal = PALETTES[style >= 0 && style < PALETTES.length ? style : 0];
        VertexConsumer out = buffers.m_6299_(RenderType.m_110502_());
        Matrix4f m = pose.m_85850_().m_252922_();
        // Pulsing a little, like it's straining to hold together.
        float pulse = 1.0F + 0.05F * (float) Math.sin(t * 1.3F);
        sphere(out, m, CORE * pulse, pal.core[0], pal.core[1], pal.core[2], 0.95F);
        sphere(out, m, CORE * 1.5F * pulse, pal.glow[0], pal.glow[1], pal.glow[2], 0.45F);
        for (int i = 0; i < BANDS; i++) {
            // Each band its own fixed tilt (golden-angle spread) and speed.
            float tiltA = i * 2.399F;
            float tiltB = i * 1.13F + 0.4F;
            Quaternionf q = new Quaternionf().rotationY(tiltA).rotateX(tiltB);
            float speed = 0.55F + (i % 4) * 0.18F;
            float r = 0.095F + 0.065F * ((i * 37) % 10) / 10.0F;
            arc(out, m, q, r * pulse, 0.008F, t * speed + i, 3.6F, pal.bands[0], pal.bands[1], pal.bands[2], 0.75F);
        }
        sphere(out, m, SHELL * pulse, pal.shell[0], pal.shell[1], pal.shell[2], pal.shellAlpha);
        for (int i = 0; i < STREAKS; i++) {
            Quaternionf q = new Quaternionf().rotationY(i * 1.9F + t * 0.05F).rotateX(i * 0.77F + 0.9F);
            float r = 0.18F + 0.05F * (i % 3) / 2.0F;
            arc(out, m, q, r, 0.005F, t * (0.9F + 0.1F * i) + i * 2.0F, 2.2F, pal.streaks[0], pal.streaks[1], pal.streaks[2], 0.5F);
        }
        switch (style) {
            case RasenganStyle.CLOAK -> flames(out, m, t);
            case RasenganStyle.SIX_PATHS -> halo(out, m, t);
            case RasenganStyle.SAGE -> sphere(out, m, SHELL * 1.18F * pulse, 1.0F, 0.55F, 0.15F, 0.12F);
            case RasenganStyle.BARYON -> embers(out, m, t);
            default -> {
            }
        }
        if (ball.f_19797_ < FORMING) {
            forming(out, m, t);
        }
    }

    /** Cloak: flame tongues licking off it, flickering. */
    private static void flames(VertexConsumer out, Matrix4f m, float t) {
        for (int i = 0; i < 14; i++) {
            Vector3f d = new Quaternionf().rotationY(i * 2.399F).rotateX(i * 0.9F + 0.3F).transform(new Vector3f(0.0F, 1.0F, 0.0F));
            float flick = 0.5F + 0.5F * (float) Math.sin(t * 2.3F + i * 1.7F);
            float len = 0.05F + 0.09F * flick;
            Vector3f a = new Vector3f(d).mul(SHELL * 0.9F);
            Vector3f b = new Vector3f(d).mul(SHELL + len).add(0.0F, len * 0.6F, 0.0F);
            line(out, m, a, b, 0.012F * (0.6F + flick), 1.0F, 0.45F + 0.3F * flick, 0.1F, 0.6F * flick + 0.2F);
        }
    }

    /** Six Paths: a slow golden halo round it, and small gold orbs circling. */
    private static void halo(VertexConsumer out, Matrix4f m, float t) {
        Quaternionf tilt = new Quaternionf().rotationX(0.35F).rotateY(t * 0.08F);
        arc(out, m, tilt, 0.26F, 0.012F, t * 0.15F, (float) (Math.PI * 2.0D), 1.0F, 0.85F, 0.35F, 0.55F);
        for (int i = 0; i < 6; i++) {
            float a = t * 0.12F + i * (float) (Math.PI / 3.0D);
            Vector3f p = tilt.transform(new Vector3f((float) Math.cos(a) * 0.3F, 0.0F, (float) Math.sin(a) * 0.3F));
            Matrix4f at = new Matrix4f(m).translate(p);
            sphere(out, at, 0.02F, 1.0F, 0.85F, 0.3F, 0.9F);
        }
    }

    /** Baryon: embers flying off it, fading as they go. */
    private static void embers(VertexConsumer out, Matrix4f m, float t) {
        for (int i = 0; i < 12; i++) {
            // Each ember a 20-tick life on its own clock, in its own direction.
            float life = ((t + i * 7.3F) % 20.0F) / 20.0F;
            Vector3f d = new Quaternionf().rotationY(i * 2.1F + (float) Math.floor((t + i * 7.3F) / 20.0F)).rotateX(i * 1.37F)
                    .transform(new Vector3f(0.0F, 1.0F, 0.0F));
            Vector3f a = new Vector3f(d).mul(SHELL + life * 0.3F);
            Vector3f b = new Vector3f(d).mul(SHELL + life * 0.3F + 0.03F);
            line(out, m, a, b, 0.008F, 1.0F, 0.5F + 0.3F * (1.0F - life), 0.15F, 0.9F * (1.0F - life));
        }
    }

    /** Chakra wisps spiralling in from all round into the palm while it forms. */
    private static void forming(VertexConsumer out, Matrix4f m, float t) {
        float k = Math.min(1.0F, t / FORMING);
        float alpha = 0.8F * (1.0F - k);
        for (int i = 0; i < 8; i++) {
            Quaternionf q = new Quaternionf().rotationY(i * 0.785F).rotateX(i * 1.3F);
            Vector3f prev = null;
            for (int s = 0; s <= 16; s++) {
                float f = s / 16.0F;
                // Further out the earlier it is; winds round as it comes in.
                float rad = 0.12F + (0.9F - 0.7F * k) * (1.0F - f);
                float a = f * 4.0F + t * 0.6F + i;
                Vector3f p = q.transform(new Vector3f((float) Math.cos(a) * rad, (1.0F - f) * 0.15F, (float) Math.sin(a) * rad));
                if (prev != null) {
                    line(out, m, prev, p, 0.006F, 0.5F, 0.8F, 1.0F, alpha * f);
                }
                prev = p;
            }
        }
    }

    /** A thin band round a great circle (tilted by q), as an arc of `len` radians starting at `start`, fading at its tail. */
    private static void arc(VertexConsumer out, Matrix4f m, Quaternionf q, float r, float w, float start, float len, float red, float green,
                            float blue, float alpha) {
        Vector3f n = q.transform(new Vector3f(0.0F, 1.0F, 0.0F));
        for (int s = 0; s < SEG; s++) {
            float a0 = start - len * s / SEG;
            float a1 = start - len * (s + 1) / SEG;
            Vector3f p0 = q.transform(new Vector3f((float) Math.cos(a0) * r, 0.0F, (float) Math.sin(a0) * r));
            Vector3f p1 = q.transform(new Vector3f((float) Math.cos(a1) * r, 0.0F, (float) Math.sin(a1) * r));
            float fa = alpha * (1.0F - s / (float) SEG);
            float fb = alpha * (1.0F - (s + 1) / (float) SEG);
            quad(out, m, p0, p1, n, w, red, green, blue, fa, fb);
        }
    }

    private static void line(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, float w, float red, float green, float blue, float alpha) {
        Vector3f d = new Vector3f(b).sub(a);
        Vector3f n = new Vector3f(d).cross(0.0F, 1.0F, 0.0F);
        if (n.lengthSquared() < 1.0E-8F) {
            n.set(1.0F, 0.0F, 0.0F);
        }
        n.normalize();
        quad(out, m, a, b, n, w, red, green, blue, alpha, alpha);
    }

    /** A ribbon from a to b, `w` either side along n, drawn both ways round (it's seen from every side). */
    private static void quad(VertexConsumer out, Matrix4f m, Vector3f a, Vector3f b, Vector3f n, float w, float red, float green, float blue,
                             float fa, float fb) {
        float nx = n.x * w;
        float ny = n.y * w;
        float nz = n.z * w;
        v(out, m, a.x - nx, a.y - ny, a.z - nz, red, green, blue, fa);
        v(out, m, b.x - nx, b.y - ny, b.z - nz, red, green, blue, fb);
        v(out, m, b.x + nx, b.y + ny, b.z + nz, red, green, blue, fb);
        v(out, m, a.x + nx, a.y + ny, a.z + nz, red, green, blue, fa);
        v(out, m, a.x + nx, a.y + ny, a.z + nz, red, green, blue, fa);
        v(out, m, b.x + nx, b.y + ny, b.z + nz, red, green, blue, fb);
        v(out, m, b.x - nx, b.y - ny, b.z - nz, red, green, blue, fb);
        v(out, m, a.x - nx, a.y - ny, a.z - nz, red, green, blue, fa);
    }

    private static void sphere(VertexConsumer out, Matrix4f m, float r, float red, float green, float blue, float alpha) {
        int stacks = 8;
        int slices = 12;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                sp(out, m, r, i, j, stacks, slices, red, green, blue, alpha);
                sp(out, m, r, i + 1, j, stacks, slices, red, green, blue, alpha);
                sp(out, m, r, i + 1, j + 1, stacks, slices, red, green, blue, alpha);
                sp(out, m, r, i, j + 1, stacks, slices, red, green, blue, alpha);
            }
        }
    }

    private static void sp(VertexConsumer out, Matrix4f m, float r, int stack, int slice, int stacks, int slices, float red, float green,
                           float blue, float alpha) {
        double polar = Math.PI * stack / stacks;
        double around = Math.PI * 2.0D * slice / slices;
        v(out, m, (float) (Math.sin(polar) * Math.cos(around)) * r, (float) Math.cos(polar) * r, (float) (Math.sin(polar) * Math.sin(around)) * r,
                red, green, blue, alpha);
    }

    private static void v(VertexConsumer out, Matrix4f m, float x, float y, float z, float red, float green, float blue, float alpha) {
        out.m_252986_(m, x, y, z).m_85950_(red, green, blue, alpha).m_5752_();
    }
}
