package net.homer.ninjatools;

import java.awt.image.BufferedImage;
import java.util.function.BiConsumer;

/**
 * Offline pictures of HeavenlyFx (the game's own geometry) through ShurikenPreview's renderer, from where the
 * player's camera actually is in each beat. Build + run: tools/preview/fx/run_heavenly.sh -> output/heavenly_*.png
 */
public final class HeavenlyPreview {
    static float[] v(double x, double y, double z) {
        return new float[] {(float) x, (float) y, (float) z};
    }

    static float[] rel(float[] w, float[] cam) {
        return new float[] {w[0] - cam[0], w[1] - cam[1], w[2] - cam[2]};
    }

    /** A rough cloud layer at height h (vanilla-like flat puffy slabs with gaps), drawn into the SOFT pass. */
    static void clouds(ShurikenFx.Mesh m, float[] cam, float h, float[] hole, float holeR) {
        java.util.Random r = new java.util.Random(5L);
        for (int x = -160; x < 160; x += 12) {
            for (int z = -160; z < 220; z += 12) {
                if (r.nextFloat() < 0.25F) {
                    continue;
                }
                float cx = x + 6;
                float cz = z + 6;
                if (hole != null && Math.hypot(cx - hole[0], cz - hole[2]) < holeR) {
                    continue;
                }
                float[][] q = new float[4][];
                float[][] c = {{x, h, z}, {x + 12, h, z}, {x + 12, h, z + 12}, {x, h, z + 12}};
                for (int k = 0; k < 4; k++) {
                    float[] p = rel(c[k], cam);
                    q[k] = new float[] {p[0], p[1], p[2], 0.95F, 0.96F, 1.0F, 0.8F};
                }
                m.quad(ShurikenFx.SOFT, q[0], q[1], q[2], q[3]);
            }
        }
    }

    static BufferedImage at(String label, int scene, float[] cam, float[] look, BiConsumer<ShurikenFx.Mesh, float[]> draw) {
        return ShurikenPreview.free(label, scene, cam, look, draw);
    }

    public static void main(String[] args) throws Exception {
        String out = args.length > 0 ? args[0] : ".";
        final long seed = 9L;
        // 1. The comet and the burning streak, from behind Naruto as he rushes after it (camera 4 back, 15 deg down).
        float[] dir = v(0, 0.03, 1);
        BufferedImage[] chase = new BufferedImage[4];
        float[] ticks = {2, 6, 12, 40};
        for (int i = 0; i < 4; i++) {
            final float t = ticks[i];
            // Comet flew from z=1.5 at 2.5 blocks a tick for 14 ticks, then slowed; Naruto rushes behind at 3.5.
            final double cz = 1.5 + Math.min(t, 14) * 2.5 + Math.max(0, t - 14) * 0.4;
            final double nz = t < 20 ? Math.max(0, cz - 10) : 6;
            final double comet = cz - nz;
            final boolean flying = t < 20;
            chase[i] = ShurikenPreview.shot("CHASE  tick " + (int) t + (flying ? "  (comet " + (int) comet + " ahead)" : "  (streak left behind)"), 0, 12, false,
                    (m, cam) -> {
                        int n = 0;
                        float[][] pts = new float[64][];
                        float[] ages = new float[64];
                        for (double z = 1.5; z <= Math.min(cz, 37.5) && n < 64; z += 1.25) {
                            double laidAt = (z - 1.5) / 2.5;
                            pts[n] = rel(v(1.3, 0, z - nz), cam);
                            ages[n] = (float) (t - laidAt);
                            n++;
                        }
                        HeavenlyFx.groundBurn(m, pts, ages, n, t);
                        if (flying) {
                            HeavenlyFx.comet(m, rel(v(1.3, 1.4, comet), cam), HeavenlyFx.norm(dir), 0.9F, 9.0F, t, seed);
                            HeavenlyFx.trail(m, rel(v(0, 1.0, 0), cam), v(0, 0, 1), 5.0F, 1.0F);
                        }
                    });
        }
        ShurikenPreview.sheet(out + "/heavenly_chase.png", 2, chase);
        // 2. Up through the clouds: Naruto 14 below the layer, looking up at the target punching through.
        BufferedImage[] up = new BufferedImage[3];
        float[] punch = {3, 10, 22};
        for (int i = 0; i < 3; i++) {
            final float a = punch[i];
            up[i] = at("UP THROUGH THE CLOUDS  tick " + (int) a + "  (you 14 below the layer, looking up)", 0, v(0, 0, -6), HeavenlyFx.norm(v(0, 0.85, 0.5)),
                    (m, cam) -> {
                        clouds(m, cam, 14, null, 0);
                        HeavenlyFx.cloudPunch(m, rel(v(0, 14, 0), cam), a);
                        if (a < 8) {
                            HeavenlyFx.comet(m, rel(v(0, 14 + a * 2, 0), cam), v(0, 1, 0), 0.6F, 9.0F, a, seed);
                        }
                    });
        }
        ShurikenPreview.sheet(out + "/heavenly_up.png", 3, up);
        // 3. Above the clouds after the Rasengan: you 22 above the layer looking down; the target falls as a red streak.
        BufferedImage[] down = new BufferedImage[4];
        float[] fall = {2, 6, 20, 50};
        for (int i = 0; i < 4; i++) {
            final float a = fall[i];
            final double ty = 22 - a * 6;
            down[i] = at("DOWN  tick " + (int) a + "  (you 22 above the clouds, looking down)", 0, v(0, 46, -4), HeavenlyFx.norm(v(0, -1, 0.25)),
                    (m, cam) -> {
                        clouds(m, cam, 22, ty < 22 ? v(0, 22, 0) : null, ty < 22 ? 9 : 0);
                        if (ty < 22) {
                            HeavenlyFx.cloudSpiral(m, rel(v(0, 22, 0), cam), 30.0F, (float) ((22 - ty) / 6));
                        }
                        float[] bottom = rel(v(0, Math.max(0.5, ty), 0), cam);
                        HeavenlyFx.beam(m, rel(v(0, 44, 0), cam), bottom, a);
                        if (ty > 0.5) {
                            HeavenlyFx.comet(m, bottom, v(0, -1, 0), 0.7F, 6.0F, a, seed);
                        }
                    });
        }
        ShurikenPreview.sheet(out + "/heavenly_down.png", 2, down);
        // 4. The impact (radius 34): from up where you are (130 above, looking down) and from the side 70 away.
        BufferedImage[] blast = new BufferedImage[6];
        float[] age = {1.5F, 8, 22, 50};
        for (int i = 0; i < 4; i++) {
            final float a = age[i];
            blast[i] = at("IMPACT  tick " + a + "  (you 130 above, looking down)", 0, v(0, 130, -20), HeavenlyFx.norm(v(0, -1, 0.15)),
                    (m, cam) -> HeavenlyFx.dome(m, rel(v(0, 0, 0), cam), 34.0F, a));
        }
        blast[4] = at("IMPACT  tick 12  (from the side, 90 away)", 0, v(0, 8, -90), HeavenlyFx.norm(v(0, 0.08, 1)),
                (m, cam) -> HeavenlyFx.dome(m, rel(v(0, 0, 0), cam), 34.0F, 12));
        blast[5] = at("IMPACT  tick 2  (dark flash, from the side)", 0, v(0, 8, -90), HeavenlyFx.norm(v(0, 0.08, 1)),
                (m, cam) -> HeavenlyFx.dome(m, rel(v(0, 0, 0), cam), 34.0F, 2));
        ShurikenPreview.sheet(out + "/heavenly_impact.png", 2, blast);
    }
}
