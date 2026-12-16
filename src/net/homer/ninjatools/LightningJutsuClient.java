package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Lightning Release of the Five Elements update on screen (LightningJutsu), called by ElementPackClient: rock (the
 * Four Pillar Bind's stone pillars, the stone tile in SC's spike_stone.png) and glow (all the lightning: blue glow, white core, jagged
 * like the Chidori, ChidoriLook.jagged, re-rolled every other tick).
 * - Chidori Senbon: thin needles of lightning streaking out, a little crackle where each lands.
 * - Chidori Sharp Spear: a long jagged blade from the hand to the tip, branches flicking off, sparks at the tip.
 * - Four Pillar Bind: four pillars rising round them, lightning arcing pillar to pillar and in onto them.
 * Packets: Senbon a = tip, b = velocity, f = 0 / 1 + since it landed; Spear a = hand, b = tip, f = age; Bind a = their
 * middle, b = the ground under them, f = age.
 */
final class LightningJutsuClient {
    private LightningJutsuClient() {
    }

    private static void bolts(VertexConsumer out, ElementPackClient.Frame fr, List<Vector3f[]> lines, float w, float alpha) {
        for (Vector3f[] l : lines) {
            ElementPackClient.ribbon(out, fr.m, l[0], l[1], w, 0.35F, 0.6F, 1.0F, 0.45F * alpha);
        }
        for (Vector3f[] l : lines) {
            ElementPackClient.ribbon(out, fr.m, l[0], l[1], w * 0.3F, 0.92F, 0.96F, 1.0F, 0.95F * alpha);
        }
    }

    /** Pillar i's corner (relative to the camera) and height at age a. */
    private static Vector3f pillarBase(ElementPackClient.State s, ElementPackClient.Frame fr, int i) {
        float ang = 0.785F + i * 1.5708F;
        Vector3f g = ElementPackClient.rel(s.b, fr.cam);
        return g.add((float) Math.cos(ang) * (float) LightningJutsu.PILLAR_R, -0.4F, (float) Math.sin(ang) * (float) LightningJutsu.PILLAR_R);
    }

    private static float pillarHeight(float a) {
        float up = ElementPackClient.easeOut(a / LightningJutsu.PILLAR_RISE);
        float down = 1.0F - ElementPackClient.ease((a - (LightningJutsu.BIND_END - 8)) / 8.0F);
        return (LightningJutsu.PILLAR_H + 0.4F) * up * down;
    }

    /** SC's spike_stone.png: its bottom-right quarter is a solid stone tile. */
    private static final float TILE_U = 0.75F, TILE_V = 0.75F, TILE = 0.25F;
    /** The column's corners going round. */
    private static final float[] CX = {-1.0F, 1.0F, 1.0F, -1.0F}, CZ = {-1.0F, -1.0F, 1.0F, 1.0F};

    static void rock(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        if (s.kind != ElementPack.FOUR_PILLAR || s.b == null) {
            return;
        }
        float h = pillarHeight(s.f + fr.partial);
        if (h < 0.02F) {
            return;
        }
        float w = 0.45F;
        for (int i = 0; i < 4; i++) {
            Vector3f base = pillarBase(s, fr, i);
            // Four sides, one stone tile per block of height (the top one cut to fit), shaded a little per side.
            for (int side = 0; side < 4; side++) {
                float ax = CX[side] * w, az = CZ[side] * w, bx = CX[(side + 1) % 4] * w, bz = CZ[(side + 1) % 4] * w;
                float shade = side % 2 == 0 ? 0.9F : 0.72F;
                for (float y = 0.0F; y < h; y += 1.0F) {
                    float y1 = Math.min(h, y + 1.0F), cut = (y1 - y) * TILE;
                    ElementPackClient.vertex(out, fr, new Vector3f(base).add(ax, y, az), TILE_U, TILE_V + TILE, shade, shade, shade, 1.0F);
                    ElementPackClient.vertex(out, fr, new Vector3f(base).add(bx, y, bz), TILE_U + TILE, TILE_V + TILE, shade, shade, shade, 1.0F);
                    ElementPackClient.vertex(out, fr, new Vector3f(base).add(bx, y1, bz), TILE_U + TILE, TILE_V + TILE - cut, shade, shade, shade, 1.0F);
                    ElementPackClient.vertex(out, fr, new Vector3f(base).add(ax, y1, az), TILE_U, TILE_V + TILE - cut, shade, shade, shade, 1.0F);
                }
            }
            Vector3f top = new Vector3f(base).add(0.0F, h, 0.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(top).add(-w, 0.0F, -w), TILE_U, TILE_V, 1.0F, 1.0F, 1.0F, 1.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(top).add(-w, 0.0F, w), TILE_U, TILE_V + TILE, 1.0F, 1.0F, 1.0F, 1.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(top).add(w, 0.0F, w), TILE_U + TILE, TILE_V + TILE, 1.0F, 1.0F, 1.0F, 1.0F);
            ElementPackClient.vertex(out, fr, new Vector3f(top).add(w, 0.0F, -w), TILE_U + TILE, TILE_V, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    static void glow(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        float a = s.f + fr.partial;
        int frame = (int) (fr.time / 2.0F);
        switch (s.kind) {
            case ElementPack.CHIDORI_SENBON -> {
                Vector3f tip = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                if (s.burstAt < 0) {
                    Vector3f v = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_).normalize();
                    Vector3f tail = new Vector3f(tip).sub(new Vector3f(v).mul(1.4F));
                    ElementPackClient.ribbon(out, fr.m, tail, tip, 0.09F, 0.35F, 0.6F, 1.0F, 0.5F);
                    ElementPackClient.ribbon(out, fr.m, tail, tip, 0.03F, 0.95F, 0.97F, 1.0F, 1.0F);
                    List<Vector3f[]> lines = new ArrayList<>();
                    Random rnd = new Random(s.id * 977L + frame);
                    ChidoriLook.jagged(tail, new Vector3f(tail).sub(new Vector3f(v).mul(0.9F)).add((float) rnd.nextGaussian() * 0.2F,
                            (float) rnd.nextGaussian() * 0.2F, (float) rnd.nextGaussian() * 0.2F), rnd, lines, false);
                    bolts(out, fr, lines, 0.06F, 0.7F);
                } else {
                    float k = (ElementPackClient.ticks - s.burstAt + fr.partial) / LightningJutsu.NEEDLE_SPARK;
                    List<Vector3f[]> lines = new ArrayList<>();
                    Random rnd = new Random(s.id * 331L + frame);
                    for (int i = 0; i < 4; i++) {
                        Vector3f d = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize().mul(0.7F);
                        ChidoriLook.jagged(tip, new Vector3f(tip).add(d), rnd, lines, false);
                    }
                    bolts(out, fr, lines, 0.07F, 1.0F - k);
                    ElementPackClient.disc(out, fr.m, tip, 0.8F, 0.4F, 0.65F, 1.0F, 0.6F * (1.0F - k));
                }
            }
            case ElementPack.CHIDORI_SPEAR -> {
                Vector3f hand = ElementPackClient.rel(s.a, fr.cam);
                Vector3f tip = ElementPackClient.rel(s.b, fr.cam);
                float len = new Vector3f(tip).sub(hand).length();
                ElementPackClient.disc(out, fr.m, hand, 0.9F, 0.4F, 0.65F, 1.0F, 0.7F);
                if (len < 0.05F) {
                    return;
                }
                List<Vector3f[]> lines = new ArrayList<>();
                Random rnd = new Random(s.id * 7919L + frame);
                // The blade: two jagged strands along it (finer kinks than a bolt), a few branches.
                int segs = Math.max(3, (int) (len * 1.5F));
                for (int strand = 0; strand < 2; strand++) {
                    Vector3f prev = new Vector3f(hand);
                    for (int k = 1; k <= segs; k++) {
                        Vector3f p = new Vector3f(hand).lerp(tip, k / (float) segs);
                        if (k < segs) {
                            p.add((float) rnd.nextGaussian() * 0.12F, (float) rnd.nextGaussian() * 0.12F, (float) rnd.nextGaussian() * 0.12F);
                        }
                        lines.add(new Vector3f[] {prev, p});
                        if (rnd.nextFloat() < 0.12F) {
                            Vector3f d = new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian(), (float) rnd.nextGaussian()).normalize().mul(0.9F);
                            ChidoriLook.jagged(p, new Vector3f(p).add(d), rnd, lines, false);
                        }
                        prev = p;
                    }
                }
                float fade = a > LightningJutsu.SPEAR_HOLD ? Math.max(0.3F, LightningJutsu.spearLength(a)) : 1.0F;
                bolts(out, fr, lines, 0.16F, fade);
                ElementPackClient.disc(out, fr.m, tip, 1.1F, 0.5F, 0.7F, 1.0F, 0.8F * fade);
            }
            case ElementPack.FOUR_PILLAR -> {
                if (s.b == null || a < LightningJutsu.PILLAR_RISE) {
                    return;
                }
                float fade = 1.0F - ElementPackClient.ease((a - (LightningJutsu.BIND_END - 8)) / 6.0F);
                if (fade <= 0.0F) {
                    return;
                }
                float h = pillarHeight(a);
                Vector3f target = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                List<Vector3f[]> lines = new ArrayList<>();
                Random rnd = new Random(s.id * 131L + frame);
                Vector3f[] tops = new Vector3f[4];
                for (int i = 0; i < 4; i++) {
                    tops[i] = pillarBase(s, fr, i).add(0.0F, h - 0.2F, 0.0F);
                }
                for (int i = 0; i < 4; i++) {
                    ChidoriLook.jagged(tops[i], tops[(i + 1) % 4], rnd, lines, false);
                    ChidoriLook.jagged(tops[i], target, rnd, lines, rnd.nextFloat() < 0.5F);
                    // Low arcs too, a cage.
                    Vector3f lo = pillarBase(s, fr, i).add(0.0F, h * 0.45F, 0.0F);
                    Vector3f lo2 = pillarBase(s, fr, (i + 1) % 4).add(0.0F, h * 0.45F, 0.0F);
                    ChidoriLook.jagged(lo, lo2, rnd, lines, false);
                }
                bolts(out, fr, lines, 0.11F, fade);
                ElementPackClient.disc(out, fr.m, target, 1.8F, 0.4F, 0.65F, 1.0F, 0.45F * fade);
            }
            default -> {
            }
        }
    }
}
