package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Block plans for Hashirama's two Ultimates, plain numbers only (no Minecraft classes), so the same code builds them in
 * game (WoodDragon, FlowerWorld) and in the offline preview (tools/preview/WoodPreview.java + wood_preview.py).
 * Each block is {x, y, z, kind, tick}: when it goes in, counted from the start.
 *
 * Wood Dragon (the user's reference: Hashirama's dragon looming over Madara): relative to the target's feet, the
 * caster towards -z. A long wooden serpent bursts up out of the ground off to one side, arcs high over, comes down
 * behind the target and coils round them one and a half times (open in the middle, where they are), then its neck rises
 * and the head hangs over them from the far side looking down at them and back towards the caster: open jaws with
 * teeth, horns swept back, a curled snout, spikes down its back.
 *
 * Flower Tree World (the user's reference: Kajukai Korin, thick rounded roots, big pink lotuses, yellow pollen): heights
 * are ABOVE THE LOCAL GROUND (y = height over the ground at that x, z), round the caster. Thick roots hump up out of the
 * land and dive back in all round, a few tall twisted trunks with huge lotuses on top, lotuses on stems between them.
 */
final class WoodShapes {
    static final int BODY = 0;
    static final int STREAK = 1;
    static final int HORN = 2;
    static final int TOOTH = 3;
    static final int DARK = 4;
    static final int ROOT = 5;
    static final int MOSS = 6;
    static final int PETAL = 7;
    static final int PETAL_IN = 8;
    static final int CENTRE = 9;
    static final int STEM = 10;

    /** Dragon timing: the body grows out from the tail over GROW ticks. */
    static final int DRAGON_GROW = 36;
    /** Flower world timing: roots, then trunks, then the blooms. */
    static final int ROOTS_UNTIL = 26;
    static final int TRUNKS_UNTIL = 40;
    static final int BLOOM_UNTIL = 56;
    static final int WORLD_RADIUS = 30;

    private WoodShapes() {
    }

    private static final class Plan {
        final Map<Long, int[]> blocks = new HashMap<>();

        void put(int x, int y, int z, int kind, int tick, boolean over) {
            long key = ((long) (x + 512) << 42) | ((long) (y + 512) << 21) | (z + 512);
            int[] old = blocks.get(key);
            if (old == null) {
                blocks.put(key, new int[]{x, y, z, kind, tick});
            } else if (over) {
                old[3] = kind;
                old[4] = Math.min(old[4], tick);
            } else if (tick < old[4]) {
                old[4] = tick;
            }
        }

        void remove(int x, int y, int z) {
            blocks.remove(((long) (x + 512) << 42) | ((long) (y + 512) << 21) | (z + 512));
        }

        List<int[]> list() {
            return new ArrayList<>(blocks.values());
        }
    }

    // ---- vectors ----------------------------------------------------------------------------------------------

    private static double[] v(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    private static double[] add(double[] a, double[] b, double k) {
        return v(a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k);
    }

    private static double[] sub(double[] a, double[] b) {
        return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
    }

    private static double len(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    private static double[] norm(double[] a) {
        double l = len(a);
        return l < 1.0E-9D ? v(0, 1, 0) : v(a[0] / l, a[1] / l, a[2] / l);
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
    }

    private static double[] catmull(double[] p0, double[] p1, double[] p2, double[] p3, double t) {
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = 0.5D * (2 * p1[i] + (-p0[i] + p2[i]) * t + (2 * p0[i] - 5 * p1[i] + 4 * p2[i] - p3[i]) * t * t
                    + (-p0[i] + 3 * p1[i] - 3 * p2[i] + p3[i]) * t * t * t);
        }
        return r;
    }

    /** Fills a ball. */
    private static void ball(Plan plan, double[] c, double r, int kind, int tick, boolean over) {
        int R = (int) Math.ceil(r);
        for (int x = (int) Math.floor(c[0]) - R; x <= (int) Math.floor(c[0]) + R; x++) {
            for (int y = (int) Math.floor(c[1]) - R; y <= (int) Math.floor(c[1]) + R; y++) {
                for (int z = (int) Math.floor(c[2]) - R; z <= (int) Math.floor(c[2]) + R; z++) {
                    double dx = x + 0.5D - c[0];
                    double dy = y + 0.5D - c[1];
                    double dz = z + 0.5D - c[2];
                    if (dx * dx + dy * dy + dz * dz <= r * r) {
                        plan.put(x, y, z, kind, tick, over);
                    }
                }
            }
        }
    }

    /** A cone from base (radius r0) along dir for length, tapering to r1. */
    private static void spike(Plan plan, double[] base, double[] dir, double length, double r0, double r1, int kind, int tick) {
        double[] d = norm(dir);
        for (double s = 0; s <= length; s += 0.35D) {
            double k = s / length;
            ball(plan, add(base, d, s), r0 + (r1 - r0) * k, kind, tick + (int) (k * 3), true);
        }
    }

    // ---- the Wood Dragon ----------------------------------------------------------------------------------------

    static List<int[]> dragon(long seed) {
        Random rnd = new Random(seed);
        Plan plan = new Plan();
        List<double[]> ctrl = new ArrayList<>();
        ctrl.add(v(-28, -10, -8));
        ctrl.add(v(-24, -1, -6));
        ctrl.add(v(-20, 11, -2));
        ctrl.add(v(-13, 23, 5));
        ctrl.add(v(-2, 29, 12));
        ctrl.add(v(9, 24, 13));
        ctrl.add(v(11, 14, 8));
        ctrl.add(v(7, 7, 3));
        // The coil: a turn and a quarter round the target, low, coming down (open in the middle where they are).
        double coilR = 4.4D;
        double a0 = Math.atan2(3.0D, 7.0D);
        int coilPts = 10;
        for (int i = 1; i <= coilPts; i++) {
            double k = i / (double) coilPts;
            double a = a0 + k * Math.PI * 2.5D;
            ctrl.add(v(Math.cos(a) * coilR, 6.0D - k * 4.5D, Math.sin(a) * coilR));
        }
        // The neck rises out of the coil behind them, arches over, and the head hangs above them facing you.
        ctrl.add(v(0.5, 4, 7.5));
        ctrl.add(v(0, 11, 10.5));
        ctrl.add(v(0, 19, 10.0));
        ctrl.add(v(0, 23, 6.5));
        double[] headBase = v(0, 22, 3.5);
        ctrl.add(headBase);
        ctrl.add(v(0, 19, -1.0));
        // Dense centreline.
        List<double[]> line = new ArrayList<>();
        for (int i = 1; i < ctrl.size() - 2; i++) {
            for (int s = 0; s < 10; s++) {
                line.add(catmull(ctrl.get(i - 1), ctrl.get(i), ctrl.get(i + 1), ctrl.get(i + 2), s / 10.0D));
            }
        }
        line.add(headBase);
        double total = 0;
        double[] arc = new double[line.size()];
        for (int i = 1; i < line.size(); i++) {
            total += len(sub(line.get(i), line.get(i - 1)));
            arc[i] = total;
        }
        double nextSpike = 6.0D;
        for (int i = 0; i < line.size(); i++) {
            double t = arc[i] / total;
            double r = t < 0.12D ? 1.8D + (3.6D - 1.8D) * (t / 0.12D) : t < 0.55D ? 3.6D : t < 0.8D ? 3.0D : 3.0D - (t - 0.8D) / 0.2D * 0.4D;
            int tick = 2 + (int) (t * DRAGON_GROW);
            double[] c = line.get(i);
            double[] tan = norm(sub(line.get(Math.min(line.size() - 1, i + 1)), line.get(Math.max(0, i - 1))));
            ball(plan, c, r, BODY, tick, false);
            // Dark streaks running along it, like the reference's black lines.
            double[] up = norm(sub(v(0, 1, 0), add(v(0, 0, 0), tan, dot(v(0, 1, 0), tan))));
            double[] side = norm(cross(tan, up));
            for (int s = 0; s < 3; s++) {
                double a = s * 2.1D + arc[i] * 0.11D;
                double[] at = add(add(c, up, Math.cos(a) * (r - 0.3D)), side, Math.sin(a) * (r - 0.3D));
                plan.put((int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2]), STREAK, tick, true);
            }
            // Spikes down its back.
            if (arc[i] >= nextSpike && t > 0.08D && t < 0.93D) {
                nextSpike = arc[i] + 4.0D + rnd.nextDouble() * 1.5D;
                double[] back = norm(add(up, tan, -0.6D));
                spike(plan, add(c, up, r - 0.6D), back, 3.5D + rnd.nextDouble() * 2.0D, 1.5D, 0.3D, HORN, tick);
            }
        }
        head(plan, headBase, norm(v(-0.55, -0.42, -1)), 1.45D, 2 + DRAGON_GROW);
        return plan.list();
    }

    /** The head at base, looking along f, S times the base size: skull, open jaws with teeth, curled snout, eyes, horns. */
    private static void head(Plan plan, double[] base, double[] f, double S, int tick) {
        double[] r = norm(cross(f, v(0, 1, 0)));
        double[] u = norm(cross(r, f));
        // Skull: wide at the back, its brow ridge jutting over the eyes.
        for (double s = -1.5; s <= 3.0; s += 0.3) {
            double k = (s + 1.5) / 4.5;
            ball(plan, add(add(base, f, s * S), u, 0.6 * S), (3.4 - Math.abs(k - 0.5) * 1.2) * S, BODY, tick, true);
        }
        for (int side = -1; side <= 1; side += 2) {
            ball(plan, add(add(add(base, f, 2.7 * S), u, 2.6 * S), r, side * 1.9 * S), 1.3 * S, STREAK, tick, true);
        }
        // Upper jaw: long, flat, tapering, its tip curling down into the snout.
        double[] jawStart = add(add(base, f, 2.5 * S), u, 0.4 * S);
        double jawLen = 9.0 * S;
        for (double s = 0; s <= jawLen; s += 0.35) {
            double k = s / jawLen;
            double w = (2.8 - 1.2 * k) * S;
            double[] c = add(jawStart, f, s);
            for (double dw = -w; dw <= w; dw += 0.45) {
                for (double dh = 0; dh <= (2.0 - k * 0.6) * S; dh += 0.45) {
                    double[] p = add(add(c, r, dw), u, dh);
                    plan.put((int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2]), BODY, tick + 2, true);
                }
            }
            if (((int) (s / 0.35)) % 5 == 0 && s > 1.5) {
                for (int side = -1; side <= 1; side += 2) {
                    double[] tp = add(add(c, r, side * (w - 0.4)), u, -0.3);
                    spike(plan, tp, v(-u[0], -u[1], -u[2]), 1.6 * S, 0.5, 0.2, TOOTH, tick + 3);
                }
            }
        }
        double[] tip = add(jawStart, f, jawLen);
        for (double a = 0; a <= Math.PI * 0.8; a += 0.12) {
            double[] p = add(add(tip, f, Math.sin(a) * 1.8 * S), u, (-(1 - Math.cos(a)) * 1.8 + 1.0) * S);
            ball(plan, p, (1.4 - a * 0.25) * S, BODY, tick + 3, true);
        }
        // Lower jaw, dropped wide open.
        double open = Math.toRadians(36);
        double[] lf = norm(add(add(v(0, 0, 0), f, Math.cos(open)), u, -Math.sin(open)));
        double[] lu = norm(cross(r, lf));
        double[] lowStart = add(add(base, f, 2.0 * S), u, -1.6 * S);
        double lowLen = 7.5 * S;
        for (double s = 0; s <= lowLen; s += 0.35) {
            double k = s / lowLen;
            double w = (2.4 - 1.0 * k) * S;
            double[] c = add(lowStart, lf, s);
            for (double dw = -w; dw <= w; dw += 0.45) {
                for (double dh = -1.3 * S; dh <= 0; dh += 0.45) {
                    double[] p = add(add(c, r, dw), lu, dh);
                    plan.put((int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2]), BODY, tick + 2, true);
                }
            }
            if (((int) (s / 0.35)) % 5 == 2 && s > 1.5) {
                for (int side = -1; side <= 1; side += 2) {
                    double[] tp = add(add(c, r, side * (w - 0.4)), lu, 0.3);
                    spike(plan, tp, lu, 1.4 * S, 0.45, 0.2, TOOTH, tick + 3);
                }
            }
        }
        // The mouth's dark inside, between the jaws at the back.
        ball(plan, add(add(base, f, 3.0 * S), u, -0.7 * S), 1.5 * S, DARK, tick + 2, true);
        // Eyes: deep dark sockets under the brows.
        for (int side = -1; side <= 1; side += 2) {
            ball(plan, add(add(add(base, f, 3.2 * S), u, 1.6 * S), r, side * 2.1 * S), 0.8 * S, DARK, tick + 2, true);
        }
        // Horns swept back, three pairs, and a crest.
        for (int i = 0; i < 3; i++) {
            for (int side = -1; side <= 1; side += 2) {
                double[] hb = add(add(add(base, f, (1.2 - i * 1.6) * S), u, (2.4 - i * 0.3) * S), r, side * (1.6 + i * 0.5) * S);
                double[] dir = add(add(add(v(0, 0, 0), f, -1.0), u, 0.55 - i * 0.1), r, side * 0.5);
                spike(plan, hb, dir, (7.0 - i * 1.5) * S, 1.1 * S, 0.3, HORN, tick + 3);
            }
        }
        spike(plan, add(add(base, f, -0.5 * S), u, 3.2 * S), add(add(v(0, 0, 0), f, -1.0), u, 0.8), 6.0 * S, 1.0 * S, 0.3, HORN, tick + 3);
    }

    // ---- the Flower Tree World ----------------------------------------------------------------------------------

    static List<int[]> flowerWorld(long seed) {
        Random rnd = new Random(seed);
        Plan plan = new Plan();
        // Roots humping out of the land and back in, all round.
        int roots = 17;
        for (int i = 0; i < roots; i++) {
            double a = (i + rnd.nextDouble() * 0.7) / roots * Math.PI * 2.0D;
            double d0 = 4.0D + rnd.nextDouble() * (WORLD_RADIUS - 12);
            double length = 9.0D + rnd.nextDouble() * 11.0D;
            double h = 2.5D + rnd.nextDouble() * 4.0D;
            double tube = 1.3D + rnd.nextDouble() * 0.9D;
            boolean twoHumps = rnd.nextInt(3) == 0;
            double dirA = a + (rnd.nextDouble() - 0.5D) * 1.4D;
            double bend = (rnd.nextDouble() - 0.5D) * 0.8D;
            double[] start = v(Math.cos(a) * d0, 0, Math.sin(a) * d0);
            for (double s = 0; s <= 1.0D; s += 0.02D) {
                double ang = dirA + bend * s;
                double[] p = v(start[0] + Math.cos(ang) * length * s, 0, start[2] + Math.sin(ang) * length * s);
                double hump = twoHumps ? Math.abs(Math.sin(Math.PI * 2.0D * s)) : Math.sin(Math.PI * s);
                p[1] = h * hump - tube * 0.7D;
                if (Math.hypot(p[0], p[2]) > WORLD_RADIUS) {
                    break;
                }
                int tick = (int) (Math.hypot(p[0], p[2]) / WORLD_RADIUS * ROOTS_UNTIL);
                ball(plan, p, tube * (1.0D - 0.25D * Math.abs(s - 0.5D)), ROOT, tick, false);
            }
        }
        // Tall twisted trunks, each with a huge lotus on top.
        int trunks = 5;
        for (int i = 0; i < trunks; i++) {
            double a = (i + 0.3D + rnd.nextDouble() * 0.4D) / trunks * Math.PI * 2.0D;
            double d = 10.0D + rnd.nextDouble() * 12.0D;
            double h = 10.0D + rnd.nextDouble() * 7.0D;
            double leanA = rnd.nextDouble() * Math.PI * 2.0D;
            double[] top = null;
            for (double y = -1; y <= h; y += 0.4D) {
                double k = y / h;
                double lean = k * k * 2.5D;
                double[] c = v(Math.cos(a) * d + Math.cos(leanA) * lean, y, Math.sin(a) * d + Math.sin(leanA) * lean);
                double r = 2.4D - 1.3D * k + (k < 0.15D ? (0.15D - k) * 6.0D : 0.0D);
                int tick = ROOTS_UNTIL - 6 + (int) (k * (TRUNKS_UNTIL - ROOTS_UNTIL + 6));
                ball(plan, c, r, ROOT, tick, false);
                // Twisting grain.
                double g = y * 0.7D;
                double[] gp = v(c[0] + Math.cos(g) * (r - 0.3D), y, c[2] + Math.sin(g) * (r - 0.3D));
                plan.put((int) Math.floor(gp[0]), (int) Math.floor(gp[1]), (int) Math.floor(gp[2]), MOSS, tick, true);
                top = c;
            }
            lotus(plan, add(top, v(0, 1, 0), 1.0D), 6.0D + rnd.nextDouble() * 1.5D, TRUNKS_UNTIL, rnd);
        }
        // Lotuses on stems between them.
        int stems = 9;
        for (int i = 0; i < stems; i++) {
            double a = rnd.nextDouble() * Math.PI * 2.0D;
            double d = 6.0D + rnd.nextDouble() * (WORLD_RADIUS - 9);
            double h = 3.0D + rnd.nextDouble() * 5.0D;
            double bendA = rnd.nextDouble() * Math.PI * 2.0D;
            double[] c = null;
            for (double y = 0; y <= h; y += 0.3D) {
                double k = y / h;
                c = v(Math.cos(a) * d + Math.cos(bendA) * k * k * 1.5D, y, Math.sin(a) * d + Math.sin(bendA) * k * k * 1.5D);
                plan.put((int) Math.floor(c[0]), (int) Math.floor(c[1]), (int) Math.floor(c[2]), STEM, TRUNKS_UNTIL - 6 + (int) (k * 6), false);
            }
            lotus(plan, add(c, v(0, 1, 0), 0.6D), 3.5D + rnd.nextDouble() * 1.5D, TRUNKS_UNTIL, rnd);
        }
        // Moss over the roots' tops.
        List<int[]> all = plan.list();
        for (int[] b : all) {
            if (b[3] == ROOT && !plan.blocks.containsKey(((long) (b[0] + 512) << 42) | ((long) (b[1] + 1 + 512) << 21) | (b[2] + 512))
                    && rnd.nextInt(3) != 0) {
                b[3] = MOSS;
            }
        }
        // Keep the caster's own spot open.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 4; y++) {
                    plan.remove(x, y, z);
                }
            }
        }
        return plan.list();
    }

    /** A lotus at c: green sepals, two rings of pointed petals opening up and out, a glowing centre. */
    private static void lotus(Plan plan, double[] c, double size, int start, Random rnd) {
        int bloom = BLOOM_UNTIL - start;
        ball(plan, add(c, v(0, 1, 0), -0.6D), size * 0.35D, STEM, start, true);
        double spin = rnd.nextDouble() * Math.PI;
        int outer = 7;
        for (int ring = 0; ring < 2; ring++) {
            int n = ring == 0 ? outer : 6;
            double lift = Math.toRadians(ring == 0 ? 38 : 64);
            double length = size * (ring == 0 ? 1.0D : 0.75D);
            int kind = ring == 0 ? PETAL : PETAL_IN;
            for (int i = 0; i < n; i++) {
                double a = spin + (i + ring * 0.5D) / n * Math.PI * 2.0D;
                double[] out = v(Math.cos(a) * Math.cos(lift), Math.sin(lift), Math.sin(a) * Math.cos(lift));
                double[] across = v(-Math.sin(a), 0, Math.cos(a));
                for (double s = 0.3D; s <= length; s += 0.3D) {
                    double k = s / length;
                    // Pointed: widest a third of the way, cupped up at the edges, the tip curling out.
                    double w = size * 0.26D * Math.sin(Math.PI * Math.min(1.0D, k * 1.1D)) * (1.0D - k * 0.45D);
                    double[] mid = add(add(c, out, s), v(0, 1, 0), k * k * size * 0.15D);
                    for (double dw = -w; dw <= w; dw += 0.3D) {
                        double cup = (dw / Math.max(w, 0.01D)) * (dw / Math.max(w, 0.01D)) * size * 0.12D;
                        double[] p = add(add(mid, across, dw), v(0, 1, 0), cup);
                        int tick = start + (int) ((ring == 0 ? 0.0D : 0.4D) * bloom + k * 0.6D * bloom);
                        plan.put((int) Math.floor(p[0]), (int) Math.floor(p[1]), (int) Math.floor(p[2]), kind, tick, true);
                    }
                }
            }
        }
        ball(plan, add(c, v(0, 1, 0), 0.3D), Math.max(0.8D, size * 0.28D), CENTRE, start + bloom / 2, true);
    }
}
