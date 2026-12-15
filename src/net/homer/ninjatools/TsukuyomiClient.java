package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Tsukuyomi world, as in the anime (the user's reference: Kakashi on the cross): for the victim, a negative flash,
 * then everything turns near black with white outlines under a red-orange sky (ninjatools:shaders/post/tsukuyomi_world,
 * which reads the depth buffer for the sky and the outlines; the old flat red filter if that fails to load). Their
 * camera swings round to face them, they hang on a cross (drawn behind them, arms out with the nt_crucified pose) and
 * a crowd of the caster (copies of the caster's own skin in Akatsuki robes, katanas in hand) stands round them, one
 * after another dashing in to stab them (in step with Tsukuyomi.STAB_START / STAB_EVERY). A 72 hour clock runs out.
 * The caster only sees the negative flash: for them it's over in an instant.
 *
 * SRG names: m_109128_ GameRenderer.loadEffect (private), m_109086_ shutdownEffect, m_109149_ currentEffect, f_91063_
 * gameRenderer, f_91073_ level, f_91074_ player, f_91066_ options, m_92176_/m_92157_ get/setCameraType, m_91290_
 * getEntityRenderDispatcher, m_114384_ render, m_91269_ renderBuffers, m_110104_ bufferSource, m_109911_/m_109912_
 * endBatch, m_269166_ debugQuads, m_6815_ getEntity, m_36316_ getGameProfile, m_6034_ setPos, f_19854_..f_19856_
 * xo/yo/zo, m_146922_ setYRot, f_19859_ yRotO, f_20883_..f_20886_ body/head rot, m_8061_ setItemSlot, f_20921_/f_20920_
 * attackAnim/oAttackAnim, f_20912_ swingingArm, m_146908_ getYRot, m_20182_ position, m_90583_ Camera.getPosition.
 */
final class TsukuyomiClient {
    private static final ResourceLocation INVERT = new ResourceLocation("minecraft", "shaders/post/invert.json");
    private static final ResourceLocation WORLD = new ResourceLocation("ninjatools", "shaders/post/tsukuyomi_world.json");
    private static final ResourceLocation FALLBACK = new ResourceLocation("ninjatools", "shaders/post/tsukuyomi.json");
    private static final ResourceLocation POSE_LAYER = new ResourceLocation("ninjatools", "tsukuyomi");
    private static final int INVERT_TICKS = 4;
    private static final int COPIES = 18;
    private static final int DASH = 6;
    private static final int FULL_BRIGHT = 15728880;
    private static final Logger LOG = LogManager.getLogger("ninjatools/tsukuyomi");

    /** One of the caster's copies: where it stands round the victim (angle, distance). */
    private record Spot(double angle, double dist) {
    }

    private static Method loadEffect;
    private static int ticks;
    private static int total;
    private static boolean victim;
    private static int casterId;
    private static CameraType cameraBefore;
    private static Vec3 centre;
    private static float facing;
    private static final List<Spot> SPOTS = new ArrayList<>();
    private static final List<RemotePlayer> COPY = new ArrayList<>();
    private static boolean animator;
    private static boolean copiesBroken;

    private TsukuyomiClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(TsukuyomiClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, TsukuyomiClient::onRenderGui);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, TsukuyomiClient::onRender);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderNameTagEvent.class, TsukuyomiClient::onNameTag);
        MinecraftForge.EVENT_BUS.addListener(TsukuyomiClient::onClientCommands);
        animator = ModList.get().isLoaded("playeranimator");
        if (animator) {
            try {
                Pose.init();
            } catch (Throwable t) {
                animator = false;
                LOG.warn("No crucified pose: {}", t.toString());
            }
        }
    }

    /** /ntpreview tsukuyomi | koto: shows you what the victim sees, on yourself, with no damage (client only). */
    private static void onClientCommands(net.minecraftforge.client.event.RegisterClientCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.m_82127_("ntpreview")
                .then(net.minecraft.commands.Commands.m_82127_("tsukuyomi").executes(ctx -> {
                    Minecraft mc = Minecraft.m_91087_();
                    start(72, true, mc.f_91074_.m_19879_());
                    return 1;
                }))
                .then(net.minecraft.commands.Commands.m_82127_("koto").executes(ctx -> {
                    Minecraft mc = Minecraft.m_91087_();
                    KotoClient.start(mc.f_91074_.m_19879_(), Kotoamatsukami.CINEMATIC, true);
                    return 1;
                })));
    }

    /** From the server: ticks 0 ends it early. */
    static void start(int length, boolean isVictim, int caster) {
        if (length <= 0) {
            stop();
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91074_ == null) {
            return;
        }
        stop();
        ticks = length;
        total = length;
        victim = isVictim;
        casterId = caster;
        shader(INVERT);
        if (!victim) {
            return;
        }
        centre = mc.f_91074_.m_20182_();
        facing = mc.f_91074_.m_146908_();
        cameraBefore = mc.f_91066_.m_92176_();
        mc.f_91066_.m_92157_(CameraType.THIRD_PERSON_FRONT);
        if (animator) {
            Pose.play(mc.f_91074_, true);
        }
        makeCopies(mc);
    }

    private static void stop() {
        Minecraft mc = Minecraft.m_91087_();
        if (total > 0) {
            mc.f_91063_.m_109086_();
            if (victim) {
                if (cameraBefore != null) {
                    mc.f_91066_.m_92157_(cameraBefore);
                }
                if (animator && mc.f_91074_ != null) {
                    Pose.play(mc.f_91074_, false);
                }
            }
        }
        cameraBefore = null;
        COPY.clear();
        SPOTS.clear();
        ticks = 0;
        total = 0;
    }

    private static void shader(ResourceLocation id) {
        GameRenderer renderer = Minecraft.m_91087_().f_91063_;
        try {
            if (loadEffect == null) {
                loadEffect = ObfuscationReflectionHelper.findMethod(GameRenderer.class, "m_109128_", ResourceLocation.class);
            }
            loadEffect.invoke(renderer, id);
            if (renderer.m_109149_() == null && id == WORLD) {
                LOG.warn("Tsukuyomi world shader didn't load, using the flat red one");
                loadEffect.invoke(renderer, FALLBACK);
            }
        } catch (Exception e) {
            LOG.warn("Tsukuyomi shader {} failed: {}", id, e.toString());
        }
    }

    private static void makeCopies(Minecraft mc) {
        Random rand = new Random(casterId * 31L + total);
        double front = Math.toRadians(facing + 90.0F);
        for (int i = 0; i < COPIES; i++) {
            double dist = i < 6 ? 2.6D + rand.nextDouble() * 1.2D : 4.0D + rand.nextDouble() * 4.5D;
            double angle;
            int tries = 0;
            do {
                angle = rand.nextDouble() * Math.PI * 2.0D;
                tries++;
            } while (tries < 20 && dist < 6.0D && Math.abs(wrap(angle - front)) < Math.toRadians(40.0D));
            SPOTS.add(new Spot(angle, dist));
        }
        if (copiesBroken) {
            return;
        }
        try {
            Entity caster = mc.f_91073_.m_6815_(casterId);
            Player from = caster instanceof Player p ? p : mc.f_91074_;
            Item robe = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "akatsuki_robebody"));
            Item katana = ForgeRegistries.ITEMS.getValue(new ResourceLocation("narutomod", "katana_1"));
            for (int i = 0; i < COPIES; i++) {
                RemotePlayer copy = new RemotePlayer(mc.f_91073_, from.m_36316_());
                if (robe != null) {
                    copy.m_8061_(EquipmentSlot.CHEST, new ItemStack(robe));
                }
                if (katana != null) {
                    copy.m_8061_(EquipmentSlot.MAINHAND, new ItemStack(katana));
                }
                copy.f_20912_ = InteractionHand.MAIN_HAND;
                COPY.add(copy);
            }
        } catch (RuntimeException e) {
            copiesBroken = true;
            COPY.clear();
            LOG.warn("No Tsukuyomi copies: {}", e.toString());
        }
    }

    private static double wrap(double a) {
        while (a > Math.PI) {
            a -= Math.PI * 2.0D;
        }
        while (a < -Math.PI) {
            a += Math.PI * 2.0D;
        }
        return a;
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || total == 0) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) {
            COPY.clear();
            ticks = 0;
            total = 0;
            return;
        }
        ticks--;
        if (total - ticks == INVERT_TICKS) {
            if (victim) {
                shader(WORLD);
            } else {
                mc.f_91063_.m_109086_();
            }
        }
        if (victim && mc.f_91066_.m_92176_() != CameraType.THIRD_PERSON_FRONT) {
            mc.f_91066_.m_92157_(CameraType.THIRD_PERSON_FRONT);
        }
        if (ticks <= 0) {
            stop();
        }
    }

    /** Which copy is stabbing at this moment (-1: none), and how far into its dash (0..1). */
    private static int stabber(float age) {
        if (age < Tsukuyomi.STAB_START) {
            return -1;
        }
        int k = (int) ((age - Tsukuyomi.STAB_START) / Tsukuyomi.STAB_EVERY);
        // The near ring takes turns, with someone from further back now and then.
        return k % 4 == 3 ? 6 + (k * 5) % (COPIES - 6) : (k * 7) % 6;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && total > 0 && victim) {
            copyDepth();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || total == 0 || !victim || centre == null) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        Vec3 cam = event.getCamera().m_90583_();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        float age = total - ticks + event.getPartialTick();
        try {
            drawCross(buffers.m_6299_(RenderType.m_269166_()), stack.m_85850_().m_252922_(), cam);
            buffers.m_109912_(RenderType.m_269166_());
            if (COPY.isEmpty()) {
                return;
            }
            int stab = stabber(age);
            float into = age < Tsukuyomi.STAB_START ? 0.0F : ((age - Tsukuyomi.STAB_START) % Tsukuyomi.STAB_EVERY) / DASH;
            for (int i = 0; i < COPY.size(); i++) {
                Spot s = SPOTS.get(i);
                double dist = s.dist;
                float swing = 0.0F;
                if (i == stab && into < 1.0F) {
                    // In, cut, back out.
                    float k = into < 0.5F ? into * 2.0F : 2.0F - into * 2.0F;
                    dist = s.dist + (1.0D - s.dist) * k;
                    swing = into < 0.25F ? 0.0F : Math.min(1.0F, (into - 0.25F) * 2.0F);
                }
                double x = centre.f_82479_ + Math.cos(s.angle) * dist;
                double z = centre.f_82481_ + Math.sin(s.angle) * dist;
                float yaw = (float) Math.toDegrees(Math.atan2(centre.f_82481_ - z, centre.f_82479_ - x)) - 90.0F;
                RemotePlayer c = COPY.get(i);
                c.m_6034_(x, centre.f_82480_, z);
                c.f_19854_ = x;
                c.f_19855_ = centre.f_82480_;
                c.f_19856_ = z;
                c.m_146922_(yaw);
                c.f_19859_ = yaw;
                c.f_20883_ = yaw;
                c.f_20884_ = yaw;
                c.f_20885_ = yaw;
                c.f_20886_ = yaw;
                c.f_20921_ = swing;
                c.f_20920_ = swing;
                c.f_20912_ = InteractionHand.MAIN_HAND;
                mc.m_91290_().m_114384_(c, x - cam.f_82479_, centre.f_82480_ - cam.f_82480_, z - cam.f_82481_, yaw,
                        event.getPartialTick(), stack, buffers, FULL_BRIGHT);
            }
        } catch (RuntimeException e) {
            copiesBroken = true;
            COPY.clear();
            LOG.warn("Tsukuyomi copies failed to draw: {}", e.toString());
        } finally {
            buffers.m_109911_();
        }
    }

    /**
     * The world's depth, saved for the shader before Minecraft clears it to draw the hand (the shader reads it from its
     * own "depthcopy" target: without it everything reads as sky).
     */
    private static void copyDepth() {
        Minecraft mc = Minecraft.m_91087_();
        net.minecraft.client.renderer.PostChain chain = mc.f_91063_.m_109149_();
        if (chain == null) {
            return;
        }
        try {
            com.mojang.blaze3d.pipeline.RenderTarget copy = chain.m_110036_("depthcopy");
            if (copy != null) {
                copy.m_83945_(mc.m_91385_());
                mc.m_91385_().m_83947_(false);
            }
        } catch (RuntimeException e) {
            // Not our chain (the invert flash): nothing to copy into.
        }
    }

    /** The cross behind the victim: an upright and a beam at shoulder height (the shader outlines it). */
    private static void drawCross(VertexConsumer out, Matrix4f m, Vec3 cam) {
        double yaw = Math.toRadians(facing);
        // Behind them (their back), across them.
        double bx = Math.sin(yaw);
        double bz = -Math.cos(yaw);
        double sx = Math.cos(yaw);
        double sz = Math.sin(yaw);
        double cx = centre.f_82479_ + bx * 0.45D - cam.f_82479_;
        double cy = centre.f_82480_ - cam.f_82480_;
        double cz = centre.f_82481_ + bz * 0.45D - cam.f_82481_;
        box(out, m, cx, cy - 0.5D, cz, bx, bz, sx, sz, 0.35D, 0.25D, 4.4D, 0.42F);
        box(out, m, cx, cy + 1.25D, cz, bx, bz, sx, sz, 1.9D, 0.25D, 0.45D, 0.42F);
    }

    /** A box from (x,y,z) upwards, halfW across, halfD deep, h tall. */
    private static void box(VertexConsumer out, Matrix4f m, double x, double y, double z, double bx, double bz, double sx, double sz,
                            double halfW, double halfD, double h, float shade) {
        float[][] c = new float[8][];
        for (int i = 0; i < 8; i++) {
            double w = (i & 1) == 0 ? -halfW : halfW;
            double d = (i & 2) == 0 ? -halfD : halfD;
            double yy = (i & 4) == 0 ? y : y + h;
            c[i] = new float[]{(float) (x + sx * w + bx * d), (float) yy, (float) (z + sz * w + bz * d)};
        }
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        float[] light = {0.6F, 1.0F, 0.85F, 0.8F, 0.7F, 0.75F};
        for (int f = 0; f < 6; f++) {
            float s = shade * light[f];
            int[] q = faces[f];
            for (int k = 0; k < 4; k++) {
                out.m_252986_(m, c[q[k]][0], c[q[k]][1], c[q[k]][2]).m_85950_(s, s, s, 1.0F).m_5752_();
            }
            for (int k = 3; k >= 0; k--) {
                out.m_252986_(m, c[q[k]][0], c[q[k]][1], c[q[k]][2]).m_85950_(s, s, s, 1.0F).m_5752_();
            }
        }
    }

    private static void onNameTag(RenderNameTagEvent event) {
        if (!COPY.isEmpty() && event.getEntity() instanceof RemotePlayer r && COPY.contains(r)) {
            event.setResult(Event.Result.DENY);
        }
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        if (ticks <= 0 || !victim) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        Font font = mc.f_91062_;
        // 72 hours, gone in the time the jutsu lasts.
        float done = 1.0F - (ticks - event.getPartialTick()) / total;
        int left = Math.max(0, (int) (72 * 3600 * (1.0F - Math.min(1.0F, done))));
        String clock = String.format("%02d:%02d:%02d", left / 3600, left / 60 % 60, left % 60);
        g.m_280168_().m_85836_();
        g.m_280168_().m_252880_(w / 2.0F, h * 0.84F, 0.0F);
        g.m_280168_().m_85841_(2.0F, 2.0F, 1.0F);
        g.m_280056_(font, clock, -font.m_92895_(clock) / 2, 0, 0xF0E8E0, true);
        g.m_280168_().m_85849_();
        // A thin red flash at the edges on every stab.
        float age = total - ticks + event.getPartialTick();
        if (age >= Tsukuyomi.STAB_START) {
            float into = ((age - Tsukuyomi.STAB_START) % Tsukuyomi.STAB_EVERY) / DASH;
            if (into > 0.4F && into < 0.8F) {
                int a = (int) (90 * (1.0F - Math.abs(into - 0.55F) / 0.25F));
                int col = Math.max(0, a) << 24 | 0x900000;
                g.m_280509_(0, 0, w, 6, col);
                g.m_280509_(0, h - 6, w, h, col);
                g.m_280509_(0, 0, 6, h, col);
                g.m_280509_(w - 6, 0, w, h, col);
            }
        }
    }

    /** The crucified pose through the player animation library, loaded only once it's known to be there. */
    private static final class Pose {
        static void init() {
            dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(POSE_LAYER, 1100,
                    player -> new dev.kosmx.playerAnim.api.layered.ModifierLayer<>());
        }

        @SuppressWarnings("unchecked")
        static void play(AbstractClientPlayer p, boolean on) {
            try {
                dev.kosmx.playerAnim.api.layered.ModifierLayer<dev.kosmx.playerAnim.api.layered.IAnimation> layer =
                        (dev.kosmx.playerAnim.api.layered.ModifierLayer<dev.kosmx.playerAnim.api.layered.IAnimation>)
                                dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.getPlayerAssociatedData(p).get(POSE_LAYER);
                if (layer == null) {
                    return;
                }
                if (!on) {
                    layer.setAnimation(null);
                    return;
                }
                dev.kosmx.playerAnim.core.data.KeyframeAnimation anim = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry
                        .getAnimation(new ResourceLocation("ninjatools", "nt_crucified"));
                if (anim == null) {
                    LOG.warn("no nt_crucified animation; ours: {}",
                            dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry.getModAnimations("ninjatools").keySet());
                    return;
                }
                layer.setAnimation(new dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer(anim));
            } catch (RuntimeException e) {
                LOG.warn("crucified pose failed: {}", e.toString());
            }
        }
    }
}
