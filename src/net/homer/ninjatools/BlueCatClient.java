package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.client.model.ModelBigCat;
import net.narutomod.client.renderer.ScrollingTextureConsumer;
import net.narutomod.client.renderer.UnlitTranslucentType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Matatabi's Blue Flame Cat Pounce on screen (BlueCatPounce): a giant cat of blue flames round the caster, made of
 * ShinobiCraft's own pieces: its big cat model (ModelBigCat, the Lightning Panther's) drawn in Matatabi's own flame
 * texture (twotailsflames.png, scrolling, unlit see-through, like RenderTwoTails' flame layer). It grows in (FORM),
 * swipes a front paw down for each claw (CLAW_RIGHT/LEFT, with a lunge), stretches out for the pounce and tips nose
 * down with the dive (LEAP, pitch from the caster's motion), then swells and fades (END). The claw marks are burning
 * streaks raking along the ground (CatClaw), tallest at the head. Faint in your own first person view.
 *
 * SRG names: m_6815_ getEntity, m_20318_ getPosition, f_19854_/f_19855_/f_19856_ xo/yo/zo, m_171564_ bakeRoot,
 * f_104203_ xRot, m_7695_ renderToBuffer, m_85836_ pushPose, m_85849_ popPose, m_85837_ translate, m_85841_ scale,
 * m_252781_ mulPose, m_85850_ last, m_252922_ pose, m_252943_ normal, m_92176_ getCameraType, m_90612_ isFirstPerson,
 * m_6924_ getHeight, m_91269_ renderBuffers, m_110104_ bufferSource, m_109912_ endBatch.
 */
final class BlueCatClient {
    private static final ResourceLocation FLAMES = new ResourceLocation("narutomod", "textures/twotailsflames.png");
    private static final float SCALE = 7.0F;
    private static final int FULL_BRIGHT = 15728880;
    /** Claw streaks: how tall at the head and at the tail end, and how long they take to die down. */
    private static final float CLAW_HEAD_H = 5.5F;
    private static final float CLAW_TAIL_H = 1.4F;
    private static final float CLAW_FADE = 24.0F;

    private static final class Cat {
        int phase;
        double phaseStart;
        float yaw;
        double end;
    }

    private record Claw(Vec3 from, Vec3 to, double start, int life) {
    }

    private static final Map<Integer, Cat> CATS = new HashMap<>();
    private static final List<Claw> CLAWS = new ArrayList<>();
    private static ModelBigCat model;
    private static ModelPart[] legs;
    private static float[] legRest;

    private BlueCatClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, BlueCatClient::onRender);
    }

    static void cat(int entity, int phase, float yaw, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            return;
        }
        double now = mc.f_91073_.m_46467_();
        Cat c = CATS.computeIfAbsent(entity, k -> new Cat());
        c.phase = phase;
        c.phaseStart = now;
        c.yaw = yaw;
        c.end = now + ticks;
    }

    static void claw(double x0, double y0, double z0, double x1, double y1, double z1, int ticks) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            CLAWS.add(new Claw(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1), mc.f_91073_.m_46467_(), ticks));
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || CATS.isEmpty() && CLAWS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            CATS.clear();
            CLAWS.clear();
            return;
        }
        float partial = event.getPartialTick();
        double now = (double) mc.f_91073_.m_46467_() + partial;
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        RenderType type = UnlitTranslucentType.of(FLAMES);
        try {
            for (Iterator<Map.Entry<Integer, Cat>> it = CATS.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, Cat> en = it.next();
                Cat c = en.getValue();
                Entity e = mc.f_91073_.m_6815_(en.getKey());
                if (e == null || now > c.end + 1.0F || now < c.phaseStart - 200.0F) {
                    it.remove();
                    continue;
                }
                boolean firstPerson = e == mc.f_91074_ && mc.f_91066_.m_92176_().m_90612_();
                drawCat(stack, buffers, type, cam, e, c, now, partial, firstPerson);
            }
            for (Iterator<Claw> it = CLAWS.iterator(); it.hasNext(); ) {
                Claw c = it.next();
                float age = EffectTime.age(c.start, now);
                if (age > c.life || age < -40.0F) {
                    it.remove();
                    continue;
                }
                drawClaw(stack, buffers, type, cam, c, age, now, mc);
            }
        } finally {
            buffers.m_109912_(type);
        }
    }

    private static void drawCat(PoseStack stack, MultiBufferSource.BufferSource buffers, RenderType type, Vec3 cam, Entity e, Cat c,
                                double now, float partial, boolean firstPerson) {
        if (model == null) {
            model = new ModelBigCat(ModelBigCat.createBodyLayer().m_171564_());
            legs = new ModelPart[4];
            legRest = new float[4];
            for (int i = 0; i < 4; i++) {
                legs[i] = part("leg" + (i + 1));
                legRest[i] = legs[i] == null ? 0.0F : legs[i].f_104203_;
            }
        }
        float age = EffectTime.age(c.phaseStart, now);
        float scale = SCALE;
        float alpha = 0.9F;
        float lunge = 0.0F;
        float pitch = 0.0F;
        float[] leg = new float[4];
        switch (c.phase) {
            case BlueCatPounce.FORM -> {
                float g = Math.min(1.0F, age / BlueCatPounce.FORM_TICKS);
                g = 1.0F - (1.0F - g) * (1.0F - g) * (1.0F - g);
                scale *= g;
                alpha *= Math.min(1.0F, 0.3F + g);
            }
            case BlueCatPounce.CLAW_RIGHT, BlueCatPounce.CLAW_LEFT -> {
                // The paw comes up and forward, then slams down and rakes back.
                int paw = c.phase == BlueCatPounce.CLAW_RIGHT ? 0 : 1;
                float swing;
                if (age < 4.0F) {
                    swing = -2.4F * (age / 4.0F);
                } else if (age < 7.0F) {
                    swing = -2.4F + 2.8F * ((age - 4.0F) / 3.0F);
                } else {
                    swing = 0.4F * Math.max(0.0F, 1.0F - (age - 7.0F) / 5.0F);
                }
                leg[paw] = swing;
                leg[1 - paw] = 0.25F;
                lunge = (float) (2.2D * Math.sin(Math.PI * Math.max(0.0F, Math.min(1.0F, (age - 2.0F) / 10.0F))));
            }
            case BlueCatPounce.LEAP -> {
                double vx = e.m_20185_() - e.f_19854_;
                double vy = e.m_20186_() - e.f_19855_;
                double vz = e.m_20189_() - e.f_19856_;
                double hs = Math.sqrt(vx * vx + vz * vz);
                if (vy * vy + hs * hs > 0.01D) {
                    pitch = (float) Math.max(-1.0D, Math.min(1.35D, Math.atan2(-vy, Math.max(hs, 0.05D))));
                }
                boolean diving = vy < -0.5D;
                leg[0] = diving ? -1.9F : -1.3F;
                leg[1] = diving ? -1.9F : -1.3F;
                leg[2] = 1.2F;
                leg[3] = 1.2F;
            }
            default -> {
                float k = Math.min(1.0F, age / BlueCatPounce.END_TICKS);
                scale *= 1.0F + 0.35F * k;
                alpha *= 1.0F - k;
                leg[0] = -0.6F * (1.0F - k);
                leg[1] = -0.6F * (1.0F - k);
            }
        }
        if (scale <= 0.01F || alpha <= 0.01F) {
            return;
        }
        if (firstPerson) {
            alpha *= 0.25F;
        }
        for (int i = 0; i < 4; i++) {
            if (legs[i] != null) {
                legs[i].f_104203_ = legRest[i] + leg[i];
            }
        }
        Vec3 pos = e.m_20318_(partial);
        double yawRad = Math.toRadians(c.yaw);
        float fx = (float) -Math.sin(yawRad);
        float fz = (float) Math.cos(yawRad);
        float centre = 0.75F * scale;
        float scroll = (float) ((now * 0.02D) % 1.0D);
        for (int pass = 0; pass < (firstPerson ? 1 : 2); pass++) {
            float s = pass == 0 ? scale : scale * 1.06F;
            stack.m_85836_();
            try {
                stack.m_85837_(pos.f_82479_ - cam.f_82479_ + fx * lunge, pos.f_82480_ - cam.f_82480_, pos.f_82481_ - cam.f_82481_ + fz * lunge);
                stack.m_252781_(new Quaternionf().rotationY((float) Math.toRadians(180.0F - c.yaw)));
                stack.m_85837_(0.0D, centre, 0.0D);
                stack.m_252781_(new Quaternionf().rotationX(-pitch));
                stack.m_85837_(0.0D, -centre, 0.0D);
                stack.m_85841_(s, s, s);
                stack.m_85841_(-1.0F, -1.0F, 1.0F);
                stack.m_85837_(0.0D, -1.501D, 0.0D);
                VertexConsumer out = ScrollingTextureConsumer.vScroll(buffers.m_6299_(type), pass == 0 ? scroll : -scroll * 1.3F);
                model.m_7695_(stack, out, FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, pass == 0 ? alpha : alpha * 0.35F);
            } finally {
                stack.m_85849_();
            }
        }
    }

    /** A burning claw mark: two leaning sheets of blue flame along the ground, tallest where the claw is now. */
    private static void drawClaw(PoseStack stack, MultiBufferSource.BufferSource buffers, RenderType type, Vec3 cam, Claw c, float age, double now,
                                 Minecraft mc) {
        Vec3 d = c.to.m_82546_(c.from);
        double length = d.m_82553_();
        if (length < 0.5D) {
            return;
        }
        Vec3 dir = d.m_82490_(1.0D / length);
        double head = Math.min(length, age * BlueCatPounce.CLAW_SPEED);
        float rakeEnd = (float) (length / BlueCatPounce.CLAW_SPEED);
        float fade = age <= rakeEnd ? 1.0F : Math.max(0.0F, 1.0F - (age - rakeEnd) / CLAW_FADE);
        if (fade <= 0.0F || head < 0.5D) {
            return;
        }
        float scroll = (float) ((now * 0.04D) % 1.0D);
        stack.m_85836_();
        try {
            stack.m_85837_(-cam.f_82479_, -cam.f_82480_, -cam.f_82481_);
            Matrix4f pose = stack.m_85850_().m_252922_();
            Matrix3f normal = stack.m_85850_().m_252943_();
            VertexConsumer out = buffers.m_6299_(type);
            float sx = (float) -dir.f_82481_;
            float sz = (float) dir.f_82479_;
            double step = 1.0D;
            double prevD = 0.0D;
            float[] prev = column(mc, c, dir, 0.0D, head, fade);
            for (double dd = step; prevD < head; dd += step) {
                double at = Math.min(dd, head);
                float[] cur = column(mc, c, dir, at, head, fade);
                float u0 = (float) (prevD / 6.0D);
                float u1 = (float) (at / 6.0D);
                for (int lean = -1; lean <= 1; lean += 2) {
                    // Two sheets leaning out either side (a V), so it reads from every angle.
                    float ox = sx * 0.55F * lean;
                    float oz = sz * 0.55F * lean;
                    quad(out, pose, normal, prev, cur, ox, oz, u0, u1, scroll, fade);
                }
                prevD = at;
                prev = cur;
            }
        } finally {
            stack.m_85849_();
        }
    }

    /** x, ground y, z and flame height at distance `at` along a claw mark whose head is at `head`. */
    private static float[] column(Minecraft mc, Claw c, Vec3 dir, double at, double head, float fade) {
        double x = c.from.f_82479_ + dir.f_82479_ * at;
        double z = c.from.f_82481_ + dir.f_82481_ * at;
        int y = mc.f_91073_.m_6924_(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        double behind = head - at;
        float h = (float) (CLAW_TAIL_H + (CLAW_HEAD_H - CLAW_TAIL_H) * Math.exp(-behind / 7.0D));
        // Tapers to nothing right at the tip.
        h *= (float) Math.min(1.0D, behind / 1.5D + 0.2D);
        return new float[]{(float) x, y - 0.3F, (float) z, h * (0.4F + 0.6F * fade)};
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Matrix3f normal, float[] a, float[] b, float ox, float oz, float u0, float u1,
                             float scroll, float fade) {
        float alpha = 0.85F * fade;
        // Bottom edge in the trench, top edge leaning out by (ox, oz) per block of height.
        float atx = a[0] + ox * a[3];
        float atz = a[2] + oz * a[3];
        float btx = b[0] + ox * b[3];
        float btz = b[2] + oz * b[3];
        float v0 = 1.0F + scroll;
        float v1 = scroll;
        for (int side = 0; side < 2; side++) {
            // Both windings, so it's seen from either side.
            if (side == 0) {
                vertex(out, pose, normal, a[0], a[1], a[2], u0, v0, alpha);
                vertex(out, pose, normal, b[0], b[1], b[2], u1, v0, alpha);
                vertex(out, pose, normal, btx, b[1] + b[3], btz, u1, v1, 0.0F);
                vertex(out, pose, normal, atx, a[1] + a[3], atz, u0, v1, 0.0F);
            } else {
                vertex(out, pose, normal, atx, a[1] + a[3], atz, u0, v1, 0.0F);
                vertex(out, pose, normal, btx, b[1] + b[3], btz, u1, v1, 0.0F);
                vertex(out, pose, normal, b[0], b[1], b[2], u1, v0, alpha);
                vertex(out, pose, normal, a[0], a[1], a[2], u0, v0, alpha);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Matrix3f normal, float x, float y, float z, float u, float v, float alpha) {
        out.m_252986_(pose, x, y, z).m_85950_(1.0F, 1.0F, 1.0F, alpha).m_7421_(u, v).m_86008_(OverlayTexture.f_118083_).m_85969_(FULL_BRIGHT)
                .m_252939_(normal, 0.0F, 1.0F, 0.0F).m_5752_();
    }

    private static ModelPart part(String name) {
        try {
            Field f = ModelBigCat.class.getDeclaredField(name);
            f.setAccessible(true);
            return (ModelPart) f.get(model);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }
}
