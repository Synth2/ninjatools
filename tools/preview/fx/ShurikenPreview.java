package net.homer.ninjatools;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.BiConsumer;
import javax.imageio.ImageIO;

/**
 * Offline picture of ShurikenFx: the SAME geometry code the game draws, rasterised here from the player's camera
 * (third person, 4 blocks behind the eyes, 70 degree field of view) with the game's two blend modes (SOFT = alpha
 * blended far to near, GLOW = added, neither writes depth, both are hidden behind the ground and the player).
 * Build + run: tools/preview/fx/run.sh   ->  tools/preview/output/shuriken_*.png
 */
public final class ShurikenPreview {
    static final int W = 800;
    static final int H = 450;
    static final float F = (float) ((H / 2.0) / Math.tan(Math.toRadians(70.0) / 2.0));
    static final float NEAR = 0.05F;

    final float[] rgb = new float[W * H * 3];
    final float[] depth = new float[W * H];
    float[] cam;
    float[] fwd;
    float[] right;
    float[] up;

    static float[] v(double x, double y, double z) {
        return new float[] {(float) x, (float) y, (float) z};
    }

    static float[] norm(float[] a) {
        float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new float[] {a[0] / l, a[1] / l, a[2] / l};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    void camera(float[] pos, float[] look) {
        cam = pos;
        fwd = norm(look);
        right = norm(cross(fwd, v(0, 1, 0)));
        up = cross(right, fwd);
    }

    /** scene: 0 day grass, 1 night stone, 2 brown ground (reference), 3 green (reference). */
    void background(int scene) {
        float[][] sky = {{0.47F, 0.65F, 1.0F}, {0.03F, 0.04F, 0.08F}, {0.55F, 0.36F, 0.22F}, {0.42F, 0.62F, 0.34F}};
        float[][] hor = {{0.74F, 0.84F, 1.0F}, {0.06F, 0.08F, 0.13F}, {0.60F, 0.40F, 0.25F}, {0.50F, 0.70F, 0.40F}};
        float[][] g0 = {{0.33F, 0.52F, 0.20F}, {0.12F, 0.13F, 0.16F}, {0.63F, 0.40F, 0.25F}, {0.36F, 0.58F, 0.28F}};
        float[][] g1 = {{0.38F, 0.58F, 0.24F}, {0.15F, 0.16F, 0.19F}, {0.68F, 0.44F, 0.28F}, {0.40F, 0.63F, 0.31F}};
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float dx = (x - W / 2.0F + 0.5F) / F;
                float dy = (H / 2.0F - y - 0.5F) / F;
                float[] d = {fwd[0] + right[0] * dx + up[0] * dy, fwd[1] + right[1] * dx + up[1] * dy, fwd[2] + right[2] * dx + up[2] * dy};
                int i = y * W + x;
                float[] c;
                if (d[1] < -1.0E-5F && cam[1] > 0) {
                    float t = -cam[1] / d[1];
                    float px = cam[0] + d[0] * t;
                    float pz = cam[2] + d[2] * t;
                    boolean odd = ((int) Math.floor(px) + (int) Math.floor(pz) & 1) != 0;
                    float[] g = odd ? g0[scene] : g1[scene];
                    float haze = Math.min(1.0F, t / 90.0F);
                    c = new float[] {g[0] + (hor[scene][0] - g[0]) * haze, g[1] + (hor[scene][1] - g[1]) * haze, g[2] + (hor[scene][2] - g[2]) * haze};
                    depth[i] = t;
                } else {
                    float l = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
                    float k = Math.min(1.0F, Math.max(0.0F, d[1] / l * 2.2F));
                    c = new float[] {hor[scene][0] + (sky[scene][0] - hor[scene][0]) * k, hor[scene][1] + (sky[scene][1] - hor[scene][1]) * k,
                            hor[scene][2] + (sky[scene][2] - hor[scene][2]) * k};
                    depth[i] = Float.MAX_VALUE;
                }
                rgb[i * 3] = c[0];
                rgb[i * 3 + 1] = c[1];
                rgb[i * 3 + 2] = c[2];
            }
        }
    }

    /** mode 0 = opaque (writes depth), 1 = alpha blend, 2 = add. verts: n x {x y z r g b a}, world rel. camera. */
    void poly(float[][] in, int mode) {
        float[][] cs = new float[in.length][];
        for (int i = 0; i < in.length; i++) {
            float[] p = in[i];
            cs[i] = new float[] {dot(p, right), dot(p, up), dot(p, fwd), p[3], p[4], p[5], p[6]};
        }
        // Clip against the near plane.
        float[][] out = new float[in.length + 2][];
        int n = 0;
        for (int i = 0; i < cs.length; i++) {
            float[] a = cs[i];
            float[] b = cs[(i + 1) % cs.length];
            boolean ia = a[2] >= NEAR;
            boolean ib = b[2] >= NEAR;
            if (ia) {
                out[n++] = a;
            }
            if (ia != ib) {
                float t = (NEAR - a[2]) / (b[2] - a[2]);
                float[] m = new float[7];
                for (int k = 0; k < 7; k++) {
                    m[k] = a[k] + (b[k] - a[k]) * t;
                }
                out[n++] = m;
            }
        }
        if (n < 3) {
            return;
        }
        float[][] s = new float[n][];
        for (int i = 0; i < n; i++) {
            float[] p = out[i];
            s[i] = new float[] {W / 2.0F + p[0] / p[2] * F, H / 2.0F - p[1] / p[2] * F, 1.0F / p[2], p[3], p[4], p[5], p[6]};
        }
        if (n == 4) {
            tri(s[0], s[1], s[2], mode);
            tri(s[2], s[3], s[0], mode);
        } else {
            for (int i = 1; i + 1 < n; i++) {
                tri(s[0], s[i], s[i + 1], mode);
            }
        }
    }

    void tri(float[] a, float[] b, float[] c, int mode) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1.0E-6F) {
            return;
        }
        int x0 = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0]))));
        int x1 = (int) Math.min(W - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1]))));
        int y1 = (int) Math.min(H - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                float px = x + 0.5F;
                float py = y + 0.5F;
                float w0 = ((b[0] - px) * (c[1] - py) - (b[1] - py) * (c[0] - px)) / area;
                float w1 = ((c[0] - px) * (a[1] - py) - (c[1] - py) * (a[0] - px)) / area;
                float w2 = 1.0F - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) {
                    continue;
                }
                float z = 1.0F / (w0 * a[2] + w1 * b[2] + w2 * c[2]);
                int i = y * W + x;
                if (z > depth[i]) {
                    continue;
                }
                float r = w0 * a[3] + w1 * b[3] + w2 * c[3];
                float g = w0 * a[4] + w1 * b[4] + w2 * c[4];
                float bl = w0 * a[5] + w1 * b[5] + w2 * c[5];
                float al = w0 * a[6] + w1 * b[6] + w2 * c[6];
                if (mode == 0) {
                    depth[i] = z;
                    rgb[i * 3] = r;
                    rgb[i * 3 + 1] = g;
                    rgb[i * 3 + 2] = bl;
                } else if (mode == 1) {
                    rgb[i * 3] = Math.min(1.0F, rgb[i * 3] * (1 - al) + r * al);
                    rgb[i * 3 + 1] = Math.min(1.0F, rgb[i * 3 + 1] * (1 - al) + g * al);
                    rgb[i * 3 + 2] = Math.min(1.0F, rgb[i * 3 + 2] * (1 - al) + bl * al);
                } else {
                    rgb[i * 3] = Math.min(1.0F, rgb[i * 3] + r * al);
                    rgb[i * 3 + 1] = Math.min(1.0F, rgb[i * 3 + 1] + g * al);
                    rgb[i * 3 + 2] = Math.min(1.0F, rgb[i * 3 + 2] + bl * al);
                }
            }
        }
    }

    void box(double x0, double y0, double z0, double x1, double y1, double z1, float r, float g, float b) {
        double[][] p = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
        float[] shade = {0.72F, 0.9F, 0.8F, 0.8F, 1.0F, 0.55F};
        for (int f = 0; f < 6; f++) {
            float[][] q = new float[4][];
            for (int k = 0; k < 4; k++) {
                double[] w = p[faces[f][k]];
                q[k] = new float[] {(float) w[0] - cam[0], (float) w[1] - cam[1], (float) w[2] - cam[2], r * shade[f], g * shade[f], b * shade[f], 1};
            }
            poly(q, 0);
        }
    }

    /** The player at the origin facing +Z (their right is -X); arm 1 = right arm held out forward. */
    void player(boolean armOut) {
        box(-0.25, 0, -0.125, 0.25, 0.75, 0.125, 0.25F, 0.27F, 0.4F);
        box(-0.25, 0.75, -0.125, 0.25, 1.5, 0.125, 0.86F, 0.86F, 0.84F);
        box(-0.25, 1.5, -0.25, 0.25, 2.0, 0.25, 0.2F, 0.3F, 0.22F);
        box(0.25, 0.75, -0.125, 0.5, 1.5, 0.125, 0.82F, 0.82F, 0.8F);
        if (armOut) {
            box(-0.5, 1.25, -0.125, -0.25, 1.5, 0.75, 0.82F, 0.82F, 0.8F);
        } else {
            box(-0.5, 0.75, -0.125, -0.25, 1.5, 0.125, 0.82F, 0.82F, 0.8F);
        }
    }

    void fx(ShurikenFx.Mesh m) {
        for (int pass = 0; pass < 2; pass++) {
            int n = m.quads[pass];
            float[] d = m.data[pass];
            Integer[] order = new Integer[n];
            final double[] dist = new double[n];
            for (int q = 0; q < n; q++) {
                order[q] = q;
                int at = q * ShurikenFx.Mesh.STRIDE;
                double cx = (d[at] + d[at + 7] + d[at + 14] + d[at + 21]) / 4.0;
                double cy = (d[at + 1] + d[at + 8] + d[at + 15] + d[at + 22]) / 4.0;
                double cz = (d[at + 2] + d[at + 9] + d[at + 16] + d[at + 23]) / 4.0;
                dist[q] = cx * cx + cy * cy + cz * cz;
            }
            if (pass == ShurikenFx.SOFT) {
                java.util.Arrays.sort(order, (a, b) -> Double.compare(dist[b], dist[a]));
            }
            for (int k = 0; k < n; k++) {
                int at = order[k] * ShurikenFx.Mesh.STRIDE;
                float[][] q = new float[4][7];
                for (int c = 0; c < 4; c++) {
                    System.arraycopy(d, at + c * 7, q[c], 0, 7);
                }
                poly(q, pass == ShurikenFx.SOFT ? 1 : 2);
            }
        }
    }

    BufferedImage image(String label) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < W * H; i++) {
            int r = (int) (Math.min(1.0F, rgb[i * 3]) * 255);
            int g = (int) (Math.min(1.0F, rgb[i * 3 + 1]) * 255);
            int b = (int) (Math.min(1.0F, rgb[i * 3 + 2]) * 255);
            img.setRGB(i % W, i / W, r << 16 | g << 8 | b);
        }
        Graphics2D g2 = img.createGraphics();
        g2.setFont(new Font("SansSerif", Font.BOLD, 15));
        g2.setColor(new Color(0, 0, 0, 170));
        g2.fillRect(0, 0, W, 22);
        g2.setColor(Color.WHITE);
        g2.drawString(label, 8, 16);
        g2.dispose();
        return img;
    }

    static float[] rel(float[] world, float[] cam) {
        return new float[] {world[0] - cam[0], world[1] - cam[1], world[2] - cam[2]};
    }

    /** Third person behind the player at the origin: 4 blocks behind the eyes along the look direction. */
    static BufferedImage shot(String label, int scene, double pitchDown, boolean armOut, BiConsumer<ShurikenFx.Mesh, float[]> draw) {
        ShurikenPreview p = new ShurikenPreview();
        double pr = Math.toRadians(pitchDown);
        float[] look = v(0, -Math.sin(pr), Math.cos(pr));
        float[] eye = v(0, 1.62, 0);
        p.camera(v(eye[0] - look[0] * 4, eye[1] - look[1] * 4, eye[2] - look[2] * 4), look);
        p.background(scene);
        p.player(armOut);
        ShurikenFx.Mesh m = new ShurikenFx.Mesh();
        draw.accept(m, p.cam);
        p.fx(m);
        return p.image(label + "   [" + m.quads[0] + "+" + m.quads[1] + " quads]");
    }

    static BufferedImage free(String label, int scene, float[] camPos, float[] look, BiConsumer<ShurikenFx.Mesh, float[]> draw) {
        ShurikenPreview p = new ShurikenPreview();
        p.camera(camPos, look);
        p.background(scene);
        ShurikenFx.Mesh m = new ShurikenFx.Mesh();
        draw.accept(m, p.cam);
        p.fx(m);
        return p.image(label);
    }

    static void sheet(String file, int cols, BufferedImage... imgs) throws Exception {
        int rows = (imgs.length + cols - 1) / cols;
        BufferedImage out = new BufferedImage(W * cols, H * rows, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        for (int i = 0; i < imgs.length; i++) {
            g.drawImage(imgs[i], (i % cols) * W, (i / cols) * H, null);
        }
        g.dispose();
        ImageIO.write(out, "png", new File(file));
        System.out.println("wrote " + file);
    }

    public static void main(String[] args) throws Exception {
        String out = args.length > 0 ? args[0] : ".";
        final long seed = 12345L;
        final double pitch = 15;
        final float[] look = v(0, -Math.sin(Math.toRadians(pitch)), Math.cos(Math.toRadians(pitch)));
        final float[] hand = v(-0.45, 1.35, 1.05);
        // 1. Forming in the hand (scale 1 -> blade radius 0.72), day and night; then first person.
        BufferedImage[] hold = new BufferedImage[6];
        float[] forms = {0.3F, 0.6F, 1.0F};
        for (int i = 0; i < 3; i++) {
            final float form = forms[i];
            hold[i] = shot("HELD  form " + form + "  day", 0, pitch, true,
                    (m, cam) -> ShurikenFx.ball(m, rel(hand, cam), look, 0.72F, form, 40.0 + form * 30, seed, null, 1.0F, null));
        }
        hold[3] = shot("HELD  whole, night", 1, pitch, true,
                (m, cam) -> ShurikenFx.ball(m, rel(hand, cam), look, 0.72F, 1.0F, 70.0, seed, null, 1.0F, null));
        hold[4] = shot("HELD  whole, big cast (radius 1.44), day", 0, pitch, true,
                (m, cam) -> ShurikenFx.ball(m, rel(v(-0.45, 1.5, 1.4), cam), look, 1.44F, 1.0F, 70.0, seed, null, 1.0F, null));
        hold[5] = free("HELD  first person (drawn at 45%)", 0, v(0, 1.62, 0), look,
                (m, cam) -> ShurikenFx.ball(m, rel(hand, cam), look, 0.72F, 1.0F, 70.0, seed, null, 0.45F, null));
        sheet(out + "/shuriken_held.png", 3, hold);
        // 2. Thrown: flat, flying away along the look.
        final float[] flat = norm(v(0, 1, -0.38));   // RasenshurikenClient.BANK
        BufferedImage[] fly = new BufferedImage[4];
        double[][] where = {{3.0, 0.72}, {6.0, 0.72}, {5.0, 1.44}, {6.0, 0.72}};
        for (int i = 0; i < 4; i++) {
            final double[] w = where[i];
            final float[] at = v(-0.35 + look[0] * w[0], 1.35 + look[1] * w[0], 0.8 + look[2] * w[0]);
            fly[i] = shot("THROWN  " + (int) w[0] + " blocks out, radius " + w[1] + (i == 3 ? "  night" : "  day"), i == 3 ? 1 : 0, pitch, false,
                    (m, cam) -> ShurikenFx.ball(m, rel(at, cam), flat, (float) w[1], 1.0F, 77.3, seed, null, 1.0F, look));
        }
        sheet(out + "/shuriken_thrown.png", 2, fly);
        // 3. The blast: radius 8.2 (scale 2) 14 blocks ahead, growing, holding, ending; then huge, night, near and inside.
        float[] ages = {10, 16, 22, 60, 120, 192};
        BufferedImage[] blast = new BufferedImage[12];
        for (int i = 0; i < 6; i++) {
            final float age = ages[i];
            blast[i] = shot("BLAST  radius 8.2, 14 blocks ahead, tick " + (int) age, 0, pitch, false,
                    (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 14), cam), 8.2F, age, 180, seed, null));
        }
        blast[6] = shot("BLAST  radius 8.2, 14 blocks ahead, tick 60, night", 1, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 14), cam), 8.2F, 60, 180, seed, null));
        blast[7] = shot("BLAST  radius 4.1 (small cast), 10 blocks ahead, tick 60", 0, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 10), cam), 4.1F, 60, 180, seed, null));
        blast[8] = shot("BLAST  radius 11.4 (your biggest), 18 blocks ahead, tick 60", 0, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 18), cam), 11.4F, 60, 180, seed, null));
        blast[9] = shot("BLAST  radius 8.2, 5 blocks ahead: eye AT its skin, day", 0, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 5), cam), 8.2F, 60, 180, seed, null));
        blast[10] = shot("BLAST  radius 11.4, 4 blocks ahead: you are INSIDE, day", 0, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 4), cam), 11.4F, 60, 180, seed, null));
        blast[11] = shot("BLAST  radius 11.4, 4 blocks ahead: INSIDE, night", 1, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 4), cam), 11.4F, 60, 180, seed, null));
        sheet(out + "/shuriken_blast.png", 3, blast);
        // 4. Against the references: the ball from above on brown ground; the blast close on green.
        BufferedImage top = free("REFERENCE VIEW  ball from above", 2, v(0, 4.2, -0.4), v(0, -1, 0.12),
                (m, cam) -> ShurikenFx.ball(m, rel(v(0, 1.2, 0), cam), v(0, 1, 0), 1.44F, 1.0F, 12.6, seed, null, 1.0F, null));
        BufferedImage side = free("REFERENCE VIEW  blast close", 3, v(0, 3.2, -9.5), v(0, -0.05, 1),
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 2.6, 0), cam), 4.1F, 60, 180, seed, null));
        final float[] magnet = {0.3F, 0.65F, 1.0F};
        BufferedImage mb = shot("MAGNET  held, radius 1.44 (its accent)", 0, pitch, true,
                (m, cam) -> ShurikenFx.ball(m, rel(v(-0.45, 1.5, 1.4), cam), look, 1.44F, 1.0F, 70.0, seed, magnet, 1.0F, null));
        BufferedImage mbl = shot("MAGNET  blast radius 8.2, 14 blocks ahead", 0, pitch, false,
                (m, cam) -> ShurikenFx.blast(m, rel(v(0, 1.0, 14), cam), 8.2F, 60, 180, seed, magnet));
        sheet(out + "/shuriken_refs.png", 2, top, side, mb, mbl);
    }
}
