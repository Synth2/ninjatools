package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The Yin-Yang Erasure on screen (YinYangErasure).
 * - The sphere: pure white (not blue - the user's Genkidama clip) with a white glow and thin white light streaks curving
 *   into it while it forms; crushed down it goes grey then pitch black with a dark corona, then a small black ball flies.
 * - The erasing (the user's Hakai clip): the target's real model (skin, outfit, held items) is drawn through a cutter
 *   that turns it pale (the white hurt-overlay, full bright) and clips every quad against a slightly wavy line that runs
 *   from the head down to the feet - so the body is really eaten away top-down - while black and white specks peel off
 *   exactly where the line cuts the body and drift upward. Below 0 nothing is left to draw (no death tumble).
 *
 * SRG names: m_91087_ getInstance, f_91073_ level, m_6815_ getEntity, m_90583_ Camera.getPosition, m_85850_ last,
 * m_252922_ pose, m_91269_ renderBuffers, m_110104_ bufferSource, m_6299_ getBuffer, m_109912_ endBatch, m_269166_
 * debugQuads, m_110502_ lightning, m_173186_ mode, m_7392_ render, m_146908_ getYRot, m_20182_ position, m_20206_
 * getBbHeight, m_20205_ getBbWidth, m_213877_ isRemoved, m_19879_ getId, m_118093_ OverlayTexture.pack, f_173040_
 * FULL_BRIGHT; VertexConsumer: m_5483_ vertex, m_6122_ color, m_7421_ uv, m_7122_ overlayCoords, m_7120_ uv2,
 * m_5601_ normal, m_5752_ endVertex, m_7404_ defaultColor, m_141991_ unsetDefaultColor, m_5954_ vertex (all at once),
 * m_252986_ vertex(Matrix4f), m_85950_ color(float).
 */
final class YinYangClient {
    private static final class Orb {
        Vec3 c, prevC;
        float r, prevR, dark, prevDark;
        int phase, age, heard;
    }

    private static final class Dissolve {
        final int id;
        final float start;
        final Vec3 at;
        float top = 2.1F;
        float width = 0.6F;
        int edgeTick = -1;
        int edgeCount;

        Dissolve(int id, float start, Vec3 at) {
            this.id = id;
            this.start = start;
            this.at = at;
        }
    }

    private record Speck(double x, double y, double z, float vx, float vy, float vz, float born, float life, float size, boolean white,
                         float phase) {
    }

    private static final Map<Integer, Orb> ORBS = new HashMap<>();
    private static final Map<Integer, Dissolve> DISSOLVING = new HashMap<>();
    private static final List<Speck> SPECKS = new ArrayList<>();
    private static final int MAX_SPECKS = 4000;
    /** YinYangEraseFx target for Unmaking's puff (an item crumbling / reforming). */
    static final int UNMAKE = -2;
    private static final Random RNG = new Random();
    private static int ticks;
    private static float partial;
    private static boolean rerendering;

    private YinYangClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, YinYangClient::onTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, YinYangClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderLivingEvent.Pre.class, YinYangClient::onLivingPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderNameTagEvent.class, YinYangClient::onNameTag);
    }

    static void orb(int caster, double x, double y, double z, float r, float dark, int phase, int age) {
        Orb o = ORBS.computeIfAbsent(caster, k -> new Orb());
        Vec3 c = new Vec3(x, y, z);
        o.prevC = o.c == null || phase != o.phase ? c : o.c;
        o.prevR = o.c == null ? r : o.r;
        o.prevDark = o.c == null ? dark : o.dark;
        o.c = c;
        o.r = r;
        o.dark = dark;
        o.phase = phase;
        o.age = age;
        o.heard = ticks;
    }

    static void erase(int target, double x, double y, double z) {
        if (target == UNMAKE) {
            // Unmaking: the held item crumbles - a dense cloud of bigger specks, so it reads from a few blocks away.
            for (int i = 0; i < 110; i++) {
                speck(x, y, z, 0.5F, 0.02F, i % 2 == 0, 1.8F);
            }
            return;
        }
        if (target < 0) {
            // The ball went out against a wall / in the air: a quiet puff of specks.
            for (int i = 0; i < 40; i++) {
                speck(x, y, z, 0.6F, 0.03F, i % 2 == 0);
            }
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Dissolve d = new Dissolve(target, ticks, new Vec3(x, y, z));
        Entity e = mc.f_91073_ == null ? null : mc.f_91073_.m_6815_(target);
        if (e != null) {
            d.top = e.m_20206_() + 0.3F;
            d.width = e.m_20205_();
        }
        DISSOLVING.put(target, d);
        ORBS.values().removeIf(o -> o.phase == YinYangErasure.PH_FLY && o.c.m_82554_(d.at) < 6.0D);
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ticks++;
        ORBS.values().removeIf(o -> ticks - o.heard > 2);
        Minecraft mc = Minecraft.m_91087_();
        for (Iterator<Dissolve> it = DISSOLVING.values().iterator(); it.hasNext(); ) {
            Dissolve d = it.next();
            float age = ticks - d.start;
            Entity e = mc.f_91073_ == null ? null : mc.f_91073_.m_6815_(d.id);
            if (age > YinYangErasure.ERASE + 60 || age > 30 && (e == null || e.m_213877_())) {
                it.remove();
                continue;
            }
            // A model we couldn't cut (not a normal living renderer): specks along the line anyway.
            float cut = cut(d, age);
            if (age > YinYangErasure.WHITEN && cut > -0.05F && d.edgeTick < ticks - 1) {
                Vec3 base = e != null ? e.m_20182_() : d.at;
                for (int i = 0; i < 14; i++) {
                    speck(base.f_82479_ + (RNG.nextDouble() - 0.5D) * d.width, base.f_82480_ + cut, base.f_82481_ + (RNG.nextDouble() - 0.5D) * d.width,
                            0.05F, 0.0F, RNG.nextBoolean());
                }
            }
        }
        SPECKS.removeIf(s -> ticks - s.born() > s.life());
        if (mc.f_91073_ == null) {
            ORBS.clear();
            DISSOLVING.clear();
            SPECKS.clear();
        }
    }

    /** Where the cut is (height above the feet; everything above it is gone) at this age. */
    private static float cut(Dissolve d, float age) {
        if (age < YinYangErasure.WHITEN) {
            return d.top + 0.2F;
        }
        float k = (age - YinYangErasure.WHITEN) / (YinYangErasure.ERASE - YinYangErasure.WHITEN - 4.0F);
        return (d.top + 0.15F) * (1.0F - k) - 0.15F;
    }

    private static void speck(double x, double y, double z, float spread, float burst, boolean white) {
        speck(x, y, z, spread, burst, white, 1.0F);
    }

    /** Also YinYangEclipseClient (the pillar's burst). */
    static void speck(double x, double y, double z, float spread, float burst, boolean white, float scale) {
        if (SPECKS.size() >= MAX_SPECKS) {
            return;
        }
        float vx = (float) RNG.nextGaussian() * (0.012F + burst);
        float vz = (float) RNG.nextGaussian() * (0.012F + burst);
        float vy = 0.025F + RNG.nextFloat() * 0.035F + burst * 0.5F;
        SPECKS.add(new Speck(x + (RNG.nextDouble() - 0.5D) * spread, y + (RNG.nextDouble() - 0.5D) * spread * 0.4D,
                z + (RNG.nextDouble() - 0.5D) * spread, vx, vy, vz, ticks + partial, 30.0F + RNG.nextFloat() * 25.0F,
                (0.012F + RNG.nextFloat() * 0.025F) * scale, white, RNG.nextFloat() * 6.283F));
    }

    // ---------------------------------------------------------------- the erased body

    private static void onNameTag(RenderNameTagEvent event) {
        if (DISSOLVING.containsKey(event.getEntity().m_19879_())) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void onLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (rerendering || DISSOLVING.isEmpty()) {
            return;
        }
        LivingEntity e = event.getEntity();
        Dissolve d = DISSOLVING.get(e.m_19879_());
        if (d == null) {
            return;
        }
        event.setCanceled(true);
        partial = event.getPartialTick();
        float age = ticks - d.start + event.getPartialTick();
        float cut = cut(d, age);
        if (cut < -0.1F) {
            // All gone: nothing left to draw (and no death tumble).
            return;
        }
        int white = Math.round(15.0F * Math.min(1.0F, age / YinYangErasure.WHITEN));
        PoseStack stack = event.getPoseStack();
        Matrix4f inv = new Matrix4f(stack.m_85850_().m_252922_()).invert();
        MultiBufferSource real = event.getMultiBufferSource();
        Vec3 at = e.m_20182_();
        MultiBufferSource cutting = type -> new Cutter(real.m_6299_(type), type.m_173186_() == VertexFormat.Mode.QUADS, inv, cut,
                OverlayTexture.m_118093_(white, 10), d, cut >= d.top, at);
        rerendering = true;
        try {
            ((LivingEntityRenderer) event.getRenderer()).m_7392_(e, e.m_146908_(), event.getPartialTick(), stack, cutting, event.getPackedLight());
        } catch (RuntimeException ex) {
            // A renderer that won't draw through us: leave it to the fallback specks.
        } finally {
            rerendering = false;
        }
    }

    /**
     * Passes an entity's quads on, turned pale and full bright, keeping only what's below the cut (each quad clipped
     * against it, so faces are cut through, not dropped whole). Where a quad is cut, specks peel off.
     */
    private static final class Cutter implements VertexConsumer {
        private static final int STRIDE = 14;
        private final VertexConsumer out;
        private final boolean quads;
        private final Matrix4f inv;
        private final float cut;
        private final int overlay;
        private final Dissolve d;
        private final boolean whole;
        private final Vec3 at;
        private final float[] vertex = new float[STRIDE];
        private final float[][] quad = new float[4][STRIDE];
        private final float[] f = new float[4];
        private int n;
        private boolean defaultColor;
        private final float[] fixedColor = new float[4];
        private final Vector3f tmp = new Vector3f();

        Cutter(VertexConsumer out, boolean quads, Matrix4f inv, float cut, int overlay, Dissolve d, boolean whole, Vec3 at) {
            this.out = out;
            this.quads = quads;
            this.inv = inv;
            this.cut = cut;
            this.overlay = overlay;
            this.d = d;
            this.whole = whole;
            this.at = at;
        }

        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            vertex[0] = (float) x;
            vertex[1] = (float) y;
            vertex[2] = (float) z;
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            vertex[3] = r / 255.0F;
            vertex[4] = g / 255.0F;
            vertex[5] = b / 255.0F;
            vertex[6] = a / 255.0F;
            return this;
        }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            vertex[7] = u;
            vertex[8] = v;
            return this;
        }

        @Override
        public VertexConsumer m_7122_(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer m_7120_(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer m_5601_(float x, float y, float z) {
            vertex[11] = x;
            vertex[12] = y;
            vertex[13] = z;
            return this;
        }

        @Override
        public void m_7404_(int r, int g, int b, int a) {
            defaultColor = true;
            fixedColor[0] = r / 255.0F;
            fixedColor[1] = g / 255.0F;
            fixedColor[2] = b / 255.0F;
            fixedColor[3] = a / 255.0F;
        }

        @Override
        public void m_141991_() {
            defaultColor = false;
        }

        @Override
        public void m_5752_() {
            if (defaultColor) {
                System.arraycopy(fixedColor, 0, vertex, 3, 4);
            }
            if (!quads) {
                // Lines and the like: only while nothing is cut yet.
                if (whole) {
                    emit(vertex);
                }
                return;
            }
            System.arraycopy(vertex, 0, quad[n], 0, STRIDE);
            if (++n == 4) {
                n = 0;
                clipQuad();
            }
        }

        private void emit(float[] v) {
            out.m_5954_(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], overlay, LightTexture.f_173040_, v[11], v[12], v[13]);
        }

        /** How far below the cut this view-space point is, in the entity's own (world-axis) frame; < 0 = gone. */
        private float below(float[] v) {
            inv.transformPosition(v[0], v[1], v[2], tmp);
            float wave = 0.06F * (float) Math.sin(tmp.x * 11.0F + tmp.z * 7.0F) + 0.04F * (float) Math.sin(tmp.x * 5.0F - tmp.z * 13.0F);
            return cut + wave - tmp.y;
        }

        private void clipQuad() {
            boolean all = true, none = true;
            for (int i = 0; i < 4; i++) {
                f[i] = below(quad[i]);
                all &= f[i] >= 0.0F;
                none &= f[i] < 0.0F;
            }
            if (all) {
                for (float[] v : quad) {
                    emit(v);
                }
                return;
            }
            if (none) {
                return;
            }
            // Sutherland-Hodgman against the cut: up to 5 points.
            float[][] poly = new float[6][];
            int m = 0;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                if (f[i] >= 0.0F) {
                    poly[m++] = quad[i];
                }
                if (f[i] >= 0.0F != f[j] >= 0.0F) {
                    float t = f[i] / (f[i] - f[j]);
                    float[] p = new float[STRIDE];
                    for (int k = 0; k < STRIDE; k++) {
                        p[k] = quad[i][k] + (quad[j][k] - quad[i][k]) * t;
                    }
                    poly[m++] = p;
                    edgeSpeck(p);
                }
            }
            if (m == 3) {
                emit(poly[0]);
                emit(poly[1]);
                emit(poly[2]);
                emit(poly[2]);
            } else if (m == 4) {
                for (int i = 0; i < 4; i++) {
                    emit(poly[i]);
                }
            } else if (m == 5) {
                emit(poly[0]);
                emit(poly[1]);
                emit(poly[2]);
                emit(poly[3]);
                emit(poly[0]);
                emit(poly[3]);
                emit(poly[4]);
                emit(poly[4]);
            }
        }

        /** A speck where the body is being cut: a few per tick, spread over the cut line. */
        private void edgeSpeck(float[] p) {
            if (d.edgeTick != ticks) {
                d.edgeTick = ticks;
                d.edgeCount = 0;
            }
            if (d.edgeCount >= 34 || RNG.nextInt(3) != 0) {
                return;
            }
            d.edgeCount++;
            inv.transformPosition(p[0], p[1], p[2], tmp);
            speck(at.f_82479_ + tmp.x, at.f_82480_ + tmp.y, at.f_82481_ + tmp.z, 0.04F, 0.0F, RNG.nextBoolean());
        }
    }

    // ---------------------------------------------------------------- the sphere and the specks

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ORBS.isEmpty() && SPECKS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Vec3 cam = event.getCamera().m_90583_();
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        partial = event.getPartialTick();
        float now = ticks + partial;
        VertexConsumer solid = buffers.m_6299_(RenderType.m_269166_());
        for (Orb o : ORBS.values()) {
            Vector3f c = rel(o.prevC.m_82549_(o.c.m_82546_(o.prevC).m_82490_(partial)), cam);
            float r = o.prevR + (o.r - o.prevR) * partial;
            float dark = o.prevDark + (o.dark - o.prevDark) * partial;
            Vector3f view = new Vector3f(c).negate();
            if (view.lengthSquared() > 1.0E-6F) {
                view.normalize();
            }
            float v = 1.0F - dark;
            if (dark > 0.01F) {
                // Crushed down: a dark corona round it, as if it eats the light.
                ParentChildClient.band(solid, m, c, view, r * 0.98F, r * (o.phase == YinYangErasure.PH_FLY ? 2.4F : 1.45F), 0.0F, 0.0F, 0.0F,
                        0.75F * dark, 0.0F);
            }
            ParentChildClient.globe(solid, m, c, r, v, v, v, 1.0F);
            if (dark > 0.45F) {
                lightning(solid, m, c, r, now, (dark - 0.45F) / 0.55F, o);
            }
            if (o.phase != YinYangErasure.PH_FLY && o.age < YinYangErasure.CHARGE + 20) {
                float k = o.phase == YinYangErasure.PH_CHARGE ? 1.0F : Math.max(0.0F, 1.0F - (o.age - YinYangErasure.CHARGE) / 20.0F);
                streaks(solid, m, c, r, now, k);
            }
        }
        buffers.m_109912_(RenderType.m_269166_());
        VertexConsumer glow = buffers.m_6299_(RenderType.m_110502_());
        for (Orb o : ORBS.values()) {
            float dark = o.prevDark + (o.dark - o.prevDark) * partial;
            if (dark > 0.95F) {
                continue;
            }
            Vector3f c = rel(o.prevC.m_82549_(o.c.m_82546_(o.prevC).m_82490_(partial)), cam);
            float r = o.prevR + (o.r - o.prevR) * partial;
            Vector3f view = new Vector3f(c).negate().normalize();
            float w = 1.0F - dark;
            ParentChildClient.band(glow, m, c, view, r * 0.95F, r * 1.6F, 1.0F, 1.0F, 1.0F, 0.75F * w, 0.0F);
            ParentChildClient.band(glow, m, c, view, r * 1.6F, r * 2.8F, 0.9F, 0.9F, 0.95F, 0.25F * w, 0.0F);
        }
        buffers.m_109912_(RenderType.m_110502_());
        if (!SPECKS.isEmpty()) {
            VertexConsumer out = buffers.m_6299_(RenderType.m_269166_());
            for (Speck s : SPECKS) {
                float t = now - s.born();
                if (t < 0.0F || t > s.life()) {
                    continue;
                }
                float k = t / s.life();
                float swirl = 0.12F * (float) Math.sin(t * 0.18F + s.phase());
                Vector3f p = rel(new Vec3(s.x() + s.vx() * t + swirl * Math.cos(s.phase()), s.y() + s.vy() * t + 0.0005F * t * t,
                        s.z() + s.vz() * t + swirl * Math.sin(s.phase())), cam);
                float size = s.size() * (1.0F - 0.6F * k);
                float a = k < 0.6F ? 1.0F : (1.0F - k) / 0.4F;
                float col = s.white() ? 0.96F : 0.03F;
                billboard(out, m, p, size, col, col, col, a);
            }
            buffers.m_109912_(RenderType.m_269166_());
        }
    }

    /**
     * The compressed antimatter crackling (user 2026-11-18: "it should have lightning"): black bolts with a thin
     * white-hot core (Yin and Yang) licking out of it and crawling over its surface, re-drawn every other tick so they
     * flicker, more and longer as it darkens; now and then one forks down toward the ground while it's held.
     */
    private static void lightning(VertexConsumer out, Matrix4f m, Vector3f c, float r, float now, float k, Orb o) {
        int frame = (int) (now / 2.0F);
        Random rnd = new Random(o.hashCode() * 7919L + frame);
        List<Vector3f[]> lines = new ArrayList<>();
        float reach = Math.max(0.9F, r * 2.2F);
        int bolts = 3 + Math.round(9.0F * k);
        for (int i = 0; i < bolts; i++) {
            Vector3f dir = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize();
            float len = reach * (rnd.nextFloat() < 0.2F ? 1.1F + rnd.nextFloat() * 0.6F : 0.35F + rnd.nextFloat() * 0.5F) * (0.6F + 0.4F * k);
            Vector3f from = new Vector3f(dir).mul(r * 0.98F).add(c);
            ChidoriLook.jagged(from, new Vector3f(dir).mul(r + len).add(c), rnd, lines, len > reach);
        }
        // Arcs crawling over the surface: out and back in nearby.
        for (int i = 0; i < 2 + Math.round(3.0F * k); i++) {
            Vector3f a = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize();
            Vector3f b = new Vector3f(a).add((float) rnd.nextGaussian() * 0.7F, (float) rnd.nextGaussian() * 0.7F, (float) rnd.nextGaussian() * 0.7F).normalize();
            Vector3f mid = new Vector3f(a).add(b).normalize().mul(r * 1.35F).add(c);
            ChidoriLook.jagged(new Vector3f(a).mul(r).add(c), mid, rnd, lines, false);
            ChidoriLook.jagged(mid, new Vector3f(b).mul(r).add(c), rnd, lines, false);
        }
        // Held over the caster: the odd big fork down toward the ground.
        if (o.phase != YinYangErasure.PH_FLY && k > 0.5F && Math.floorMod(frame * 31 + 7, 9) == 0) {
            // Off to the side (2-4 blocks), never through the caster.
            double ang = rnd.nextDouble() * Math.PI * 2.0D;
            float side = 2.0F + rnd.nextFloat() * 2.0F;
            Vector3f to = new Vector3f(c).add((float) Math.cos(ang) * side, -(YinYangErasure.HANDS_UP + r + 0.5F), (float) Math.sin(ang) * side);
            ChidoriLook.jagged(new Vector3f(c).add(0.0F, -r, 0.0F), to, rnd, lines, true);
        }
        for (Vector3f[] l : lines) {
            ribbon(out, m, l[0], l[1], 0.035F, 0.02F, 0.0F, 0.03F, 0.95F);
        }
        for (Vector3f[] l : lines) {
            ribbon(out, m, l[0], l[1], 0.009F, 1.0F, 1.0F, 1.0F, 0.95F);
        }
    }

    /** Thin white light streaks curving in toward the sphere from far off (the Genkidama clip). */
    private static void streaks(VertexConsumer out, Matrix4f m, Vector3f c, float r, float now, float strength) {
        if (strength <= 0.0F) {
            return;
        }
        Random rr = new Random(91L);
        for (int i = 0; i < 32; i++) {
            Vector3f dir = new Vector3f((float) rr.nextGaussian(), (float) rr.nextGaussian() * 0.6F + 0.25F, (float) rr.nextGaussian()).normalize();
            Vector3f axis = new Vector3f(dir).cross(0.0F, 1.0F, 0.0F);
            if (axis.lengthSquared() < 1.0E-4F) {
                axis.set(1.0F, 0.0F, 0.0F);
            }
            axis.normalize();
            float far = r + 5.0F + rr.nextFloat() * 8.0F;
            float bend = (rr.nextBoolean() ? 1.0F : -1.0F) * (0.6F + rr.nextFloat() * 0.6F);
            float period = 14.0F + rr.nextFloat() * 10.0F;
            float p = (now / period + rr.nextFloat()) % 1.0F;
            float head = r + (far - r) * (1.0F - p);
            float tail = Math.min(far, head + 2.5F + 3.0F * (1.0F - p));
            Vector3f prev = null;
            for (int s = 0; s <= 6; s++) {
                float d = head + (tail - head) * s / 6.0F;
                // The farther out, the more it curves round (light being pulled in).
                float turn = bend * (d - r) / far;
                Vector3f q = new Vector3f(dir).rotateAxis(turn, axis.x, axis.y, axis.z).mul(d).add(c);
                if (prev != null) {
                    ribbon(out, m, prev, q, 0.04F, 1.0F, 1.0F, 1.0F, 0.9F * strength * (1.0F - s / 7.0F));
                }
                prev = q;
            }
        }
    }

    private static Vector3f rel(Vec3 p, Vec3 cam) {
        return new Vector3f((float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_));
    }

    /** A small square at p facing the camera (at the origin). */
    private static void billboard(VertexConsumer out, Matrix4f m, Vector3f p, float s, float red, float green, float blue, float alpha) {
        Vector3f toCam = new Vector3f(p).negate();
        if (toCam.lengthSquared() < 1.0E-6F) {
            return;
        }
        toCam.normalize();
        Vector3f right = new Vector3f(toCam).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize().mul(s);
        Vector3f up = new Vector3f(right).cross(toCam).normalize().mul(s);
        quad(out, m, new Vector3f(p).sub(right).sub(up), new Vector3f(p).add(right).sub(up), new Vector3f(p).add(right).add(up),
                new Vector3f(p).sub(right).add(up), red, green, blue, alpha);
    }

    /** A flat strip from a to b, w either side, turned to face the camera; both ways round. */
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
