package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/**
 * Fire Release of the Five Elements update on screen (FireJutsu), called by ElementPackClient for each pass:
 * soft (see-through: smoke, the firestorm dome), sprites (SC's own fireball art: every flame), glow (added light).
 * - Phoenix Flower: small fireballs with a short tail, a puff of flame where they burst.
 * - Running Fire: flames licking up along the line it runs, dying down over a few seconds; a pillar of fire at the end.
 * - Fire Dragon: a body of flames following the head's path, weaving, horns and glowing eyes; a big burst.
 * - Searing Migraine: a ball growing at the mouth with fire spiralling into it, thrown, then a firestorm: a dome of
 *   flame, a ring of tall flames turning round the middle, a glowing ground.
 */
final class FireJutsuClient {
    private FireJutsuClient() {
    }

    // ---------------------------------------------------------------- soft pass

    static void soft(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        if (s.kind == ElementPack.FIRE_PHOENIX_ULT && s.f >= 2.0F) {
            float t = s.f - 2.0F + fr.partial;
            Vector3f c = ElementPackClient.rel(s.a, fr.cam);
            float grow = ElementPackClient.easeOut(t / 8.0F);
            float fade = 1.0F - ElementPackClient.ease((t - (FireJutsu.MIGRAINE_STORM - 14)) / 14.0F);
            float r = (float) FireJutsu.STORM_R * grow;
            // Dome of heat over the storm, see-through orange.
            ParentChildClient.globe(out, fr.m, new Vector3f(c).add(0.0F, -r * 0.25F, 0.0F), r, 1.0F, 0.42F, 0.08F, 0.16F * fade);
            // Smoke rising off the top.
            for (int i = 0; i < 10; i++) {
                float k = ((t * 0.02F + i / 10.0F) % 1.0F);
                float ang = i * 2.4F + t * 0.03F;
                Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * r * 0.4F, r * (0.6F + k * 0.9F), (float) Math.sin(ang) * r * 0.4F);
                ElementPackClient.disc(out, fr.m, p, 2.0F + 3.0F * k, 0.12F, 0.1F, 0.09F, 0.35F * (1.0F - k) * fade);
            }
        }
        if (s.kind == ElementPack.FIRE_DRAGON && s.burstAt >= 0) {
            float t = ElementPackClient.ticks - s.burstAt + fr.partial;
            Vector3f c = ElementPackClient.rel(s.a, fr.cam);
            for (int i = 0; i < 6; i++) {
                float ang = i * 1.05F;
                Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * 1.6F, 1.0F + t * 0.18F, (float) Math.sin(ang) * 1.6F);
                ElementPackClient.disc(out, fr.m, p, 1.6F + t * 0.12F, 0.13F, 0.11F, 0.1F, 0.4F * (1.0F - t / FireJutsu.DRAGON_BOOM));
            }
        }
    }

    // ---------------------------------------------------------------- flames (SC's fireball art)

    static void sprites(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        switch (s.kind) {
            case ElementPack.PHOENIX_FLOWER -> phoenix(out, fr, s);
            case ElementPack.RUNNING_FIRE -> running(out, fr, s);
            case ElementPack.FIRE_DRAGON -> dragon(out, fr, s);
            case ElementPack.FIRE_PHOENIX_ULT -> migraine(out, fr, s);
            default -> {
            }
        }
    }

    private static void phoenix(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
        if (s.burstAt < 0) {
            Vector3f back = new Vector3f((float) -s.b.f_82479_, (float) -s.b.f_82480_, (float) -s.b.f_82481_);
            for (int i = 5; i >= 1; i--) {
                float k = i / 6.0F;
                ElementPackClient.sprite(out, fr, new Vector3f(back).mul(i * 0.32F).add(c), 0.42F * (1.0F - k * 0.75F), fr.time * 0.3F + i,
                        1.0F, 0.85F, 0.7F, 0.7F * (1.0F - k));
            }
            ElementPackClient.sprite(out, fr, c, 0.45F, fr.time * 0.4F + s.id, 1.0F, 1.0F, 1.0F, 1.0F);
        } else {
            float t = (ElementPackClient.ticks - s.burstAt + fr.partial) / FireJutsu.PHOENIX_BURST;
            for (int i = 0; i < 4; i++) {
                float ang = i * 1.57F + s.id;
                Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * 0.5F * t, 0.3F * t + i * 0.05F, (float) Math.sin(ang) * 0.5F * t);
                ElementPackClient.sprite(out, fr, p, 0.4F + 0.7F * ElementPackClient.easeOut(t), ang + t, 1.0F, 0.9F, 0.8F, 0.9F * (1.0F - t));
            }
        }
    }

    /** Flames along the line it has run (each dying down over TRAIL_BURN ticks) and the pillar. */
    private static void running(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        List<Vec3> path = s.path;
        for (int i = 0; i < path.size(); i++) {
            float since = ElementPackClient.ticks - s.laid.get(i) + fr.partial;
            float life = 1.0F - since / FireJutsu.TRAIL_BURN;
            if (life <= 0.0F) {
                continue;
            }
            float rise = Math.min(1.0F, since / 3.0F);
            float flick = 0.75F + 0.25F * (float) Math.sin(fr.time * 0.9F + i * 1.7F);
            Vector3f base = ElementPackClient.rel(path.get(i), fr.cam);
            float h = 1.5F * rise * flick * (0.35F + 0.65F * life);
            ElementPackClient.tongue(out, fr, base, h, 0.45F, 0.15F * (float) Math.sin(fr.time * 0.5F + i), Math.min(1.0F, life * 1.6F));
            ElementPackClient.tongue(out, fr, new Vector3f(base).add(0.35F, 0.0F, 0.2F), h * 0.7F, 0.32F, -0.1F, Math.min(1.0F, life * 1.3F));
        }
        if (s.burstAt < 0) {
            Vector3f head = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
            ElementPackClient.tongue(out, fr, head, 2.0F, 0.6F, 0.2F * (float) Math.sin(fr.time), 1.0F);
            ElementPackClient.sprite(out, fr, new Vector3f(head).add(0.0F, 0.5F, 0.0F), 0.7F, fr.time * 0.3F, 1.0F, 1.0F, 1.0F, 1.0F);
            return;
        }
        // The pillar: up fast, holds, sinks.
        float t = s.f + fr.partial;
        float up = ElementPackClient.easeOut(t / 4.0F);
        float down = 1.0F - ElementPackClient.ease((t - (FireJutsu.PILLAR_TICKS - 8)) / 8.0F);
        float h = 7.5F * up * down;
        if (h > 0.05F) {
            Vector3f base = ElementPackClient.rel(s.b, fr.cam);
            for (int i = 0; i < 12; i++) {
                float ang = i / 12.0F * 6.283F + fr.time * 0.12F;
                float r = 1.0F + 0.2F * (float) Math.sin(fr.time * 0.7F + i);
                Vector3f p = new Vector3f(base).add((float) Math.cos(ang) * r, 0.0F, (float) Math.sin(ang) * r);
                ElementPackClient.tongue(out, fr, p, h * (0.75F + 0.25F * ElementPackClient.hash(i, s.id)), 0.7F, 0.3F * (float) Math.sin(ang), 1.0F);
            }
            ElementPackClient.tongue(out, fr, base, h * 1.1F, 1.2F, 0.0F, 1.0F);
            for (int i = 0; i < 4; i++) {
                ElementPackClient.sprite(out, fr, new Vector3f(base).add(0.0F, h * (0.3F + i * 0.2F), 0.0F), 1.4F - i * 0.2F, fr.time * 0.2F + i, 1.0F, 1.0F, 1.0F,
                        0.85F);
            }
        }
    }

    /** Points of the dragon's body, head first: back along its path, weaving side to side. */
    private static Vector3f[] dragonBody(ElementPackClient.State s, ElementPackClient.Frame fr) {
        int n = Math.min(14, s.path.size());
        Vector3f[] pts = new Vector3f[n + 1];
        Vec3 head = s.burstAt < 0 ? ElementPackClient.at(s, fr.partial) : s.path.get(s.path.size() - 1);
        pts[0] = ElementPackClient.rel(head, fr.cam);
        for (int i = 1; i <= n; i++) {
            Vec3 p = s.path.get(s.path.size() - i);
            Vec3 q = s.path.get(Math.max(0, s.path.size() - i - 1));
            Vec3 dir = p.m_82546_(q);
            Vec3 side = new Vec3(-dir.f_82481_, 0.0D, dir.f_82479_);
            side = side.m_82556_() < 1.0E-5D ? new Vec3(1.0D, 0.0D, 0.0D) : side.m_82541_();
            double wave = Math.sin(i * 0.7D - fr.time * 0.45D) * 0.7D * Math.min(1.0D, i / 3.0D);
            double bob = Math.cos(i * 0.5D - fr.time * 0.35D) * 0.35D * Math.min(1.0D, i / 3.0D);
            pts[i] = ElementPackClient.rel(p.m_82549_(side.m_82490_(wave)).m_82520_(0.0D, bob, 0.0D), fr.cam);
        }
        return pts;
    }

    private static void dragon(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        if (s.burstAt < 0 && !s.path.isEmpty()) {
            Vector3f[] pts = dragonBody(s, fr);
            int n = pts.length - 1;
            for (int i = n; i >= 1; i--) {
                float k = i / (float) Math.max(1, n);
                float r = 1.05F * (1.0F - k * 0.75F);
                Vector3f mid = new Vector3f(pts[i]).add(pts[i - 1]).mul(0.5F);
                ElementPackClient.sprite(out, fr, pts[i], r, fr.time * 0.25F + i * 0.8F, 1.0F, 0.8F, 0.65F, 0.95F);
                ElementPackClient.sprite(out, fr, mid, r * 0.9F, -fr.time * 0.2F + i, 1.0F, 0.75F, 0.6F, 0.8F);
            }
            // Head: a big flame, a jaw of two flames ahead of it.
            Vector3f head = pts[0];
            Vector3f fwd = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_);
            if (fwd.lengthSquared() > 1.0E-6F) {
                fwd.normalize();
            }
            ElementPackClient.sprite(out, fr, head, 1.35F, fr.time * 0.15F, 1.0F, 1.0F, 1.0F, 1.0F);
            float bite = 0.25F + 0.2F * (float) Math.sin(fr.time * 0.6F);
            ElementPackClient.sprite(out, fr, new Vector3f(fwd).mul(1.1F).add(head).add(0.0F, bite, 0.0F), 0.7F, fr.time * 0.5F, 1.0F, 0.9F, 0.75F, 0.95F);
            ElementPackClient.sprite(out, fr, new Vector3f(fwd).mul(1.0F).add(head).add(0.0F, -bite, 0.0F), 0.6F, -fr.time * 0.5F, 1.0F, 0.85F, 0.7F, 0.9F);
            return;
        }
        if (s.burstAt < 0) {
            return;
        }
        // Burst: a ball of flame swelling out to the blast radius and fading (from a alone: the path may be empty).
        float t = (ElementPackClient.ticks - s.burstAt + fr.partial) / FireJutsu.DRAGON_BOOM;
        Vector3f c = ElementPackClient.rel(s.a, fr.cam);
        float r = (float) FireJutsu.DRAGON_BLAST * ElementPackClient.easeOut(t * 1.6F);
        for (int i = 0; i < 14; i++) {
            float ang = i * 2.399F;
            float el = (ElementPackClient.hash(i, s.id) - 0.35F) * 1.6F;
            Vector3f dir = new Vector3f((float) (Math.cos(ang) * Math.cos(el)), (float) Math.sin(el), (float) (Math.sin(ang) * Math.cos(el)));
            ElementPackClient.sprite(out, fr, new Vector3f(dir).mul(r * 0.6F).add(c), r * 0.55F, ang + t * 2.0F, 1.0F, 0.85F, 0.7F, 0.95F * (1.0F - t));
        }
        ElementPackClient.sprite(out, fr, c, r * 0.8F, t, 1.0F, 1.0F, 1.0F, (1.0F - t));
    }

    private static void migraine(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        if (s.f < 2.0F) {
            Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
            float r = s.f < 1.0F ? 0.3F + (FireJutsu.MIGRAINE_BALL - 0.3F) * ElementPackClient.easeOut((s.age + fr.partial) / FireJutsu.MIGRAINE_GATHER)
                    : FireJutsu.MIGRAINE_BALL;
            for (int i = 0; i < 6; i++) {
                float ang = i * 1.047F + fr.time * 0.15F;
                Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * r * 0.35F, (float) Math.sin(ang * 1.3F) * r * 0.25F, (float) Math.sin(ang) * r * 0.35F);
                ElementPackClient.sprite(out, fr, p, r * 0.8F, ang * 2.0F, 1.0F, 0.8F, 0.6F, 0.8F);
            }
            ElementPackClient.sprite(out, fr, c, r * 1.15F, fr.time * 0.1F, 1.0F, 1.0F, 1.0F, 1.0F);
            if (s.f < 1.0F) {
                // Fire drawn in, spiralling to the ball.
                for (int i = 0; i < 16; i++) {
                    float k = (fr.time * 0.06F + i / 16.0F) % 1.0F;
                    float ang = i * 2.399F + k * 4.0F;
                    float d = r + 5.0F * (1.0F - k);
                    Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * d, (float) Math.sin(i * 1.3F) * d * 0.5F, (float) Math.sin(ang) * d);
                    ElementPackClient.sprite(out, fr, p, 0.35F + 0.3F * k, ang, 1.0F, 0.85F, 0.7F, 0.8F * k);
                }
            }
            return;
        }
        float t = s.f - 2.0F + fr.partial;
        Vector3f c = ElementPackClient.rel(s.a, fr.cam);
        float grow = ElementPackClient.easeOut(t / 8.0F);
        float fade = 1.0F - ElementPackClient.ease((t - (FireJutsu.MIGRAINE_STORM - 14)) / 14.0F);
        float R = (float) FireJutsu.STORM_R;
        // The burst itself.
        if (t < 12.0F) {
            float k = t / 12.0F;
            for (int i = 0; i < 20; i++) {
                float ang = i * 2.399F;
                float el = ElementPackClient.hash(i, s.id) * 1.3F;
                Vector3f dir = new Vector3f((float) (Math.cos(ang) * Math.cos(el)), (float) Math.sin(el), (float) (Math.sin(ang) * Math.cos(el)));
                ElementPackClient.sprite(out, fr, new Vector3f(dir).mul(R * 0.7F * ElementPackClient.easeOut(k * 1.4F)).add(c), R * 0.45F, ang + k,
                        1.0F, 0.9F, 0.8F, 1.0F - k);
            }
        }
        // Two rings of tall flames turning round the middle, the outer one the other way.
        for (int ring = 0; ring < 2; ring++) {
            int n = ring == 0 ? 18 : 10;
            float rr = R * (ring == 0 ? 0.92F : 0.5F) * grow;
            float spin = (ring == 0 ? 0.05F : -0.08F) * t;
            for (int i = 0; i < n; i++) {
                float ang = i / (float) n * 6.283F + spin;
                Vector3f base = new Vector3f(c).add((float) Math.cos(ang) * rr, 0.0F, (float) Math.sin(ang) * rr);
                float h = (ring == 0 ? 7.0F : 9.0F) * grow * fade * (0.75F + 0.25F * (float) Math.sin(fr.time * 0.6F + i * 2.1F));
                ElementPackClient.tongue(out, fr, base, h, ring == 0 ? 1.4F : 1.1F, (ring == 0 ? 1.2F : -1.0F) * (float) Math.sin(ang + 1.0F), fade);
            }
        }
        // Flames boiling over the ground inside.
        for (int i = 0; i < 16; i++) {
            float d = R * (float) Math.sqrt(ElementPackClient.hash(i, 7)) * 0.85F * grow;
            float ang = i * 2.399F + t * 0.02F;
            float k = (fr.time * 0.08F + ElementPackClient.hash(i, 3)) % 1.0F;
            Vector3f p = new Vector3f(c).add((float) Math.cos(ang) * d, 0.4F + k * 3.0F, (float) Math.sin(ang) * d);
            ElementPackClient.sprite(out, fr, p, 1.0F + k * 0.8F, ang + k, 1.0F, 0.8F, 0.65F, 0.85F * (1.0F - k) * fade);
        }
    }

    // ---------------------------------------------------------------- glow pass

    static void glow(VertexConsumer out, ElementPackClient.Frame fr, ElementPackClient.State s) {
        switch (s.kind) {
            case ElementPack.PHOENIX_FLOWER -> {
                Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                if (s.burstAt < 0) {
                    ElementPackClient.disc(out, fr.m, c, 1.1F, 1.0F, 0.5F, 0.1F, 0.5F);
                } else {
                    float t = (ElementPackClient.ticks - s.burstAt + fr.partial) / FireJutsu.PHOENIX_BURST;
                    ElementPackClient.disc(out, fr.m, c, 2.2F * ElementPackClient.easeOut(t), 1.0F, 0.6F, 0.15F, 0.8F * (1.0F - t));
                }
            }
            case ElementPack.RUNNING_FIRE -> {
                // A glowing seam along the ground where it ran.
                for (int i = 1; i < s.path.size(); i++) {
                    float since = ElementPackClient.ticks - s.laid.get(i) + fr.partial;
                    float life = 1.0F - since / FireJutsu.TRAIL_BURN;
                    if (life > 0.0F) {
                        ElementPackClient.ribbon(out, fr.m, ElementPackClient.rel(s.path.get(i - 1).m_82520_(0.0D, 0.08D, 0.0D), fr.cam),
                                ElementPackClient.rel(s.path.get(i).m_82520_(0.0D, 0.08D, 0.0D), fr.cam), 0.35F, 1.0F, 0.45F, 0.08F, 0.6F * life);
                    }
                }
                if (s.burstAt >= 0) {
                    float t = s.f + fr.partial;
                    Vector3f base = ElementPackClient.rel(s.b, fr.cam);
                    float k = 1.0F - ElementPackClient.ease((t - (FireJutsu.PILLAR_TICKS - 8)) / 8.0F);
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(base).add(0.0F, 0.1F, 0.0F), 0.0F, 3.5F, 1.0F, 0.5F, 0.1F, 0.7F * k, 0.0F);
                    ElementPackClient.disc(out, fr.m, new Vector3f(base).add(0.0F, 3.0F, 0.0F), 5.0F, 1.0F, 0.5F, 0.1F, 0.45F * k);
                    if (t < 8.0F) {
                        float rr = 6.0F * ElementPackClient.easeOut(t / 8.0F);
                        ElementPackClient.groundRing(out, fr.m, new Vector3f(base).add(0.0F, 0.12F, 0.0F), rr * 0.8F, rr, 1.0F, 0.6F, 0.2F, 0.8F * (1.0F - t / 8.0F), 0.0F);
                    }
                }
            }
            case ElementPack.FIRE_DRAGON -> {
                if (s.burstAt < 0 && s.path.isEmpty()) {
                    return;
                }
                if (s.burstAt < 0) {
                    Vector3f[] pts = dragonBody(s, fr);
                    for (int i = 1; i < pts.length; i++) {
                        float k = i / (float) pts.length;
                        ElementPackClient.ribbon(out, fr.m, pts[i - 1], pts[i], 1.3F * (1.0F - k * 0.7F), 1.0F, 0.45F, 0.08F, 0.35F * (1.0F - k));
                    }
                    Vector3f head = pts[0];
                    ElementPackClient.disc(out, fr.m, head, 3.0F, 1.0F, 0.5F, 0.1F, 0.55F);
                    // Horns swept back, eyes.
                    Vector3f fwd = new Vector3f((float) s.b.f_82479_, (float) s.b.f_82480_, (float) s.b.f_82481_);
                    if (fwd.lengthSquared() > 1.0E-6F) {
                        fwd.normalize();
                    }
                    Vector3f side = new Vector3f(fwd).cross(0.0F, 1.0F, 0.0F);
                    if (side.lengthSquared() < 1.0E-4F) {
                        side.set(1.0F, 0.0F, 0.0F);
                    }
                    side.normalize();
                    for (int lr = -1; lr <= 1; lr += 2) {
                        Vector3f root = new Vector3f(head).add(new Vector3f(side).mul(0.5F * lr)).add(0.0F, 0.7F, 0.0F);
                        Vector3f tip = new Vector3f(root).add(new Vector3f(fwd).mul(-1.8F)).add(new Vector3f(side).mul(0.6F * lr)).add(0.0F, 0.9F, 0.0F);
                        ElementPackClient.ribbon(out, fr.m, root, tip, 0.12F, 1.0F, 0.85F, 0.35F, 0.9F);
                        Vector3f eye = new Vector3f(head).add(new Vector3f(side).mul(0.45F * lr)).add(new Vector3f(fwd).mul(0.7F)).add(0.0F, 0.35F, 0.0F);
                        ElementPackClient.disc(out, fr.m, eye, 0.28F, 1.0F, 1.0F, 0.75F, 1.0F);
                    }
                } else {
                    float t = (ElementPackClient.ticks - s.burstAt + fr.partial) / FireJutsu.DRAGON_BOOM;
                    Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                    ElementPackClient.disc(out, fr.m, c, 9.0F * ElementPackClient.easeOut(t * 2.0F), 1.0F, 0.55F, 0.12F, 0.8F * (1.0F - t));
                    float rr = 8.0F * ElementPackClient.easeOut(t);
                    ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, -0.8F, 0.0F), rr * 0.82F, rr, 1.0F, 0.6F, 0.2F, 0.7F * (1.0F - t), 0.0F);
                }
            }
            case ElementPack.FIRE_PHOENIX_ULT -> {
                if (s.f < 2.0F) {
                    Vector3f c = ElementPackClient.rel(ElementPackClient.at(s, fr.partial), fr.cam);
                    float r = s.f < 1.0F ? 0.3F + (FireJutsu.MIGRAINE_BALL - 0.3F) * ElementPackClient.easeOut((s.age + fr.partial) / FireJutsu.MIGRAINE_GATHER)
                            : FireJutsu.MIGRAINE_BALL;
                    ElementPackClient.disc(out, fr.m, c, r * 3.2F, 1.0F, 0.5F, 0.1F, 0.6F);
                    return;
                }
                float t = s.f - 2.0F + fr.partial;
                Vector3f c = ElementPackClient.rel(s.a, fr.cam);
                float R = (float) FireJutsu.STORM_R;
                float fade = 1.0F - ElementPackClient.ease((t - (FireJutsu.MIGRAINE_STORM - 14)) / 14.0F);
                float grow = ElementPackClient.easeOut(t / 8.0F);
                ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, 0.1F, 0.0F), 0.0F, R * 1.1F * grow, 1.0F, 0.45F, 0.08F, 0.7F * fade, 0.1F * fade);
                ElementPackClient.disc(out, fr.m, new Vector3f(c).add(0.0F, R * 0.4F, 0.0F), R * 1.8F, 1.0F, 0.45F, 0.1F, 0.5F * fade);
                if (t < 10.0F) {
                    ElementPackClient.disc(out, fr.m, new Vector3f(c).add(0.0F, 2.0F, 0.0F), R * 2.5F * ElementPackClient.easeOut(t / 4.0F), 1.0F, 0.85F, 0.55F,
                            0.9F * (1.0F - t / 10.0F));
                    for (int i = 0; i < 2; i++) {
                        float k = t / (i == 0 ? 8.0F : 10.0F);
                        if (k < 1.0F) {
                            float rr = R * 2.0F * ElementPackClient.easeOut(k);
                            ElementPackClient.groundRing(out, fr.m, new Vector3f(c).add(0.0F, 0.15F, 0.0F), rr * 0.85F, rr, 1.0F, 0.7F, 0.3F, 0.9F * (1.0F - k), 0.0F);
                        }
                    }
                }
            }
            default -> {
            }
        }
    }
}
