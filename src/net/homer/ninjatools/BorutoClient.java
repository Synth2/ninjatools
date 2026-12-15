package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Client side of the Boruto moves:
 * - Sukunahikona sizes (NinjaNet.Shrink): shrunk entities are drawn small, and their hitbox follows (Kokugan.scale
 *   asks here on the client side).
 * - Karma (NinjaNet.KarmaMarks): the stage's marks drawn over the player, glowing, and the Stage 3 horn
 *   (textures and horn shape from tools/karma_marks.py).
 * - Jōgan sight: with the Jōgan on and its sight switched on (Jutsu 1), every living thing within JOGAN_RANGE glows
 *   through walls for you (only you: the glowing flag is set on your client's copies).
 *
 * SRG names: m_115326_ addLayer, m_117386_ getParentModel, m_234338_ entityTranslucentEmissive, m_6299_ getBuffer,
 * m_7695_ renderToBuffer, f_118083_ NO_OVERLAY, m_85836_ pushPose, m_85841_ scale, m_85849_ popPose, m_91087_
 * getInstance, f_91074_ player, f_91073_ level, m_6815_ getEntity, m_6210_ refreshDimensions, m_20115_ setSharedFlag,
 * m_21023_ hasEffect, f_19619_ GLOWING, m_6844_ getItemBySlot, m_41782_ hasTag, m_41783_ getTag, m_128471_ getBoolean,
 * m_45976_ getEntitiesOfClass, m_82400_ inflate, m_19879_ getId.
 */
final class BorutoClient {
    /** [Kawaki's?][stage - 1], drawn by tools/karma_marks.py. */
    private static final ResourceLocation[][] KARMA_MARKS = new ResourceLocation[2][3];
    private static final ResourceLocation[] KARMA_HORN = {
            new ResourceLocation("ninjatools", "textures/entity/karma_horn_boruto.png"),
            new ResourceLocation("ninjatools", "textures/entity/karma_horn_kawaki.png")};
    /**
     * The Stage 3 horns: boxes along a curve, printed by "tools/karma_marks.py java" (never typed by hand). Each
     * {x0, y0, z0, x1, y1, z1, mark (1 = a blue line / red band), v (0 root .. 1 tip)} in head space (px, y down,
     * -z the face, -x the right). The horn texture is 2 x 16: column 0 the horn root to tip, column 1 the mark colour.
     */
    private static final float[][][] HORNS = {
            {{-4.1F, -5.8F, -5.1F, -0.9F, -4.2F, -3.5F, 0F, 0.0F}, {-3.25F, -5.8F, -5.16F, -2.85F, -4.2F, -5.08F, 1F, 0.0F}, {-2.25F, -5.8F, -5.16F, -1.85F, -4.2F, -5.08F, 1F, 0.0F}, {-4.197F, -6.969F, -5.064F, -1.234F, -5.369F, -3.552F, 0F, 0.125F}, {-3.425F, -6.969F, -5.124F, -3.025F, -5.369F, -5.044F, 1F, 0.125F}, {-2.499F, -6.969F, -5.124F, -2.099F, -5.369F, -5.044F, 1F, 0.125F}, {-4.225F, -8.075F, -4.894F, -1.5F, -6.475F, -3.469F, 0F, 0.25F}, {-3.531F, -8.075F, -4.954F, -3.131F, -6.475F, -4.874F, 1F, 0.25F}, {-2.679F, -8.075F, -4.954F, -2.279F, -6.475F, -4.874F, 1F, 0.25F}, {-4.184F, -9.119F, -4.589F, -1.697F, -7.519F, -3.252F, 0F, 0.375F}, {-3.568F, -9.119F, -4.649F, -3.168F, -7.519F, -4.569F, 1F, 0.375F}, {-2.791F, -9.119F, -4.649F, -2.391F, -7.519F, -4.569F, 1F, 0.375F}, {-4.075F, -10.1F, -4.15F, -1.825F, -8.5F, -2.9F, 0F, 0.5F}, {-3.537F, -10.1F, -4.21F, -3.137F, -8.5F, -4.13F, 1F, 0.5F}, {-2.834F, -10.1F, -4.21F, -2.434F, -8.5F, -4.13F, 1F, 0.5F}, {-3.897F, -11.019F, -3.577F, -1.884F, -9.419F, -2.414F, 0F, 0.625F}, {-3.437F, -11.019F, -3.637F, -3.037F, -9.419F, -3.557F, 1F, 0.625F}, {-2.808F, -11.019F, -3.637F, -2.408F, -9.419F, -3.557F, 1F, 0.625F}, {-3.65F, -11.875F, -2.869F, -1.875F, -10.275F, -1.794F, 0F, 0.75F}, {-3.268F, -11.875F, -2.929F, -2.868F, -10.275F, -2.849F, 1F, 0.75F}, {-2.713F, -11.875F, -2.929F, -2.313F, -10.275F, -2.849F, 1F, 0.75F}, {-3.334F, -12.669F, -2.027F, -1.797F, -11.069F, -1.039F, 0F, 0.875F}, {-2.95F, -13.4F, -1.05F, -1.65F, -11.8F, -0.15F, 0F, 1.0F}},
            {{2.9F, -6.7F, -2.5F, 5.9F, -3.7F, 0.5F, 0F, 0.0F}, {2.987F, -7.484F, -2.431F, 5.852F, -4.62F, 0.433F, 0F, 0.071F}, {2.687F, -6.272F, -2.731F, 6.152F, -5.832F, 0.733F, 1F, 0.071F}, {2.999F, -8.201F, -2.36F, 5.728F, -5.472F, 0.368F, 0F, 0.143F}, {2.935F, -8.851F, -2.287F, 5.528F, -6.258F, 0.306F, 0F, 0.214F}, {2.635F, -7.774F, -2.587F, 5.828F, -7.334F, 0.606F, 1F, 0.214F}, {2.796F, -9.433F, -2.212F, 5.253F, -6.976F, 0.245F, 0F, 0.286F}, {2.581F, -9.947F, -2.135F, 4.903F, -7.626F, 0.186F, 0F, 0.357F}, {2.281F, -9.007F, -2.435F, 5.203F, -8.567F, 0.486F, 1F, 0.357F}, {2.291F, -10.395F, -2.056F, 4.477F, -8.209F, 0.13F, 0F, 0.429F}, {1.925F, -10.775F, -1.975F, 3.975F, -8.725F, 0.075F, 0F, 0.5F}, {1.484F, -11.088F, -1.892F, 3.398F, -9.173F, 0.022F, 0F, 0.571F}, {0.967F, -11.333F, -1.807F, 2.745F, -9.555F, -0.028F, 0F, 0.643F}, {0.374F, -11.511F, -1.719F, 2.017F, -9.868F, -0.077F, 0F, 0.714F}, {-0.293F, -11.655F, -1.63F, 1.214F, -10.147F, -0.123F, 0F, 0.786F}, {-1.037F, -11.959F, -1.539F, 0.335F, -10.588F, -0.167F, 0F, 0.857F}, {-1.856F, -12.458F, -1.445F, -0.62F, -11.222F, -0.21F, 0F, 0.929F}, {-2.75F, -13.15F, -1.35F, -1.65F, -12.05F, -0.25F, 0F, 1.0F}}};

    static {
        for (int k = 0; k < 2; k++) {
            for (int st = 0; st < 3; st++) {
                KARMA_MARKS[k][st] = new ResourceLocation("ninjatools",
                        "textures/entity/karma_" + (k == 1 ? "kawaki" : "boruto") + "_" + (st + 1) + ".png");
            }
        }
    }
    private static final int FULL_BRIGHT = 15728880;
    private static final double JOGAN_RANGE = 48.0D;

    private static final Map<Integer, Float> SCALE = new HashMap<>();
    private static final Map<Integer, Integer> SCALE_TICKS = new HashMap<>();
    private static final Map<Integer, Integer> KARMA = new HashMap<>();
    private static final Map<Integer, Boolean> KAWAKI = new HashMap<>();
    private static final Map<Integer, Integer> KARMA_STAGE = new HashMap<>();
    private static final Set<Integer> PUSHED = new HashSet<>();
    private static final Set<Integer> GLOWING = new HashSet<>();
    private static Method setSharedFlag;
    private static boolean flagTried;

    private BorutoClient() {
    }

    static void init(IEventBus modBus) {
        Kokugan.clientScale = e -> SCALE.getOrDefault(e.m_19879_(), 1.0F);
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class, BorutoClient::onAddLayers);
        MinecraftForge.EVENT_BUS.addListener(BorutoClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderLivingEvent.Pre.class, BorutoClient::onRenderPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLivingEvent.Post.class, BorutoClient::onRenderPost);
    }

    static void shrink(int entity, float scale, int ticks) {
        if (scale == 1.0F || ticks <= 0) {
            SCALE.remove(entity);
            SCALE_TICKS.remove(entity);
        } else {
            SCALE.put(entity, scale);
            SCALE_TICKS.put(entity, ticks);
        }
        refresh(entity);
    }

    /** That player's Karma stage (0 = off), from the server's KarmaMarks. */
    static int karmaStage(Entity e) {
        return KARMA.containsKey(e.m_19879_()) ? KARMA_STAGE.getOrDefault(e.m_19879_(), 1) : 0;
    }

    /** ticks: the low 16 bits; the stage (1-3) rides above them (NinjaNet.karma). */
    static void karma(int entity, int packed, boolean kawaki) {
        int ticks = packed & 0xFFFF;
        if (ticks <= 0) {
            KARMA.remove(entity);
            KAWAKI.remove(entity);
            KARMA_STAGE.remove(entity);
        } else {
            KARMA.put(entity, ticks);
            KAWAKI.put(entity, kawaki);
            KARMA_STAGE.put(entity, Math.max(1, Math.min(3, packed >>> 16)));
        }
    }

    private static void refresh(int id) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ != null) {
            Entity e = mc.f_91073_.m_6815_(id);
            if (e != null) {
                e.m_6210_();
            }
        }
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            LivingEntityRenderer<?, ?> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer player) {
                player.m_115326_(new Marks(player));
            }
        }
    }

    private static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
        Float s = SCALE.get(event.getEntity().m_19879_());
        if (s != null) {
            PoseStack pose = event.getPoseStack();
            pose.m_85836_();
            pose.m_85841_(s, s, s);
            PUSHED.add(event.getEntity().m_19879_());
        }
    }

    private static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().m_19879_())) {
            event.getPoseStack().m_85849_();
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null || mc.f_91074_ == null) {
            SCALE.clear();
            SCALE_TICKS.clear();
            KARMA.clear();
            KAWAKI.clear();
            KARMA_STAGE.clear();
            GLOWING.clear();
            return;
        }
        for (Iterator<Map.Entry<Integer, Integer>> it = SCALE_TICKS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> e = it.next();
            if (e.getValue() <= 1) {
                it.remove();
                SCALE.remove(e.getKey());
                refresh(e.getKey());
            } else {
                e.setValue(e.getValue() - 1);
            }
        }
        for (Iterator<Map.Entry<Integer, Integer>> it = KARMA.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> e = it.next();
            if (e.getValue() <= 1) {
                it.remove();
                KAWAKI.remove(e.getKey());
                KARMA_STAGE.remove(e.getKey());
            } else {
                e.setValue(e.getValue() - 1);
            }
        }
        jogan(mc);
    }

    /** Jōgan sight: everyone near you glows, for you only. */
    private static void jogan(Minecraft mc) {
        ItemStack head = mc.f_91074_.m_6844_(EquipmentSlot.HEAD);
        boolean on = head.m_41720_() == Boruto.JOGAN.get() && head.m_41782_() && head.m_41783_().m_128471_("JoganSight");
        Set<Integer> now = new HashSet<>();
        if (on) {
            for (LivingEntity e : mc.f_91073_.m_45976_(LivingEntity.class, mc.f_91074_.m_20191_().m_82400_(JOGAN_RANGE))) {
                if (e != mc.f_91074_) {
                    glow(e, true);
                    now.add(e.m_19879_());
                }
            }
        }
        for (Integer id : GLOWING) {
            if (!now.contains(id)) {
                Entity e = mc.f_91073_.m_6815_(id);
                if (e instanceof LivingEntity le && !le.m_21023_(MobEffects.f_19619_)) {
                    glow(e, false);
                }
            }
        }
        GLOWING.clear();
        GLOWING.addAll(now);
    }

    private static void glow(Entity e, boolean on) {
        if (!flagTried) {
            flagTried = true;
            try {
                setSharedFlag = Entity.class.getDeclaredMethod("m_20115_", int.class, boolean.class);
                setSharedFlag.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                setSharedFlag = null;
            }
        }
        if (setSharedFlag != null) {
            try {
                setSharedFlag.invoke(e, 6, on);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // No Jōgan glow then.
            }
        }
    }

    /** Karma: the stage's marks over the body, glowing; in Stage 3 the horn on the head too. */
    private static final class Marks extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Marks(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                            float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
            Boolean kawaki = KAWAKI.get(player.m_19879_());
            if (kawaki == null || player.m_20145_()) {
                return;
            }
            int stage = KARMA_STAGE.getOrDefault(player.m_19879_(), 1);
            int k = kawaki ? 1 : 0;
            m_117386_().m_7695_(pose, buffers.m_6299_(RenderType.m_234338_(KARMA_MARKS[k][stage - 1])),
                    FULL_BRIGHT, OverlayTexture.f_118083_, 1.0F, 1.0F, 1.0F, 1.0F);
            if (stage >= 3) {
                pose.m_85836_();
                m_117386_().f_102808_.m_104299_(pose);
                horn(pose, buffers.m_6299_(RenderType.m_110458_(KARMA_HORN[k])), HORNS[k], light);
                pose.m_85849_();
            }
        }

        private static final int[][] FACES = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {4, 5, 1, 0}, {3, 2, 6, 7}};
        private static final float[][] NORMALS = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}};

        /** The horn's boxes, each one flat colour from the horn texture. */
        private static void horn(PoseStack pose, VertexConsumer out, float[][] boxes, int light) {
            Matrix4f m = pose.m_85850_().m_252922_();
            Matrix3f nm = pose.m_85850_().m_252943_();
            float px = 1.0F / 16.0F;
            for (float[] b : boxes) {
                float u = b[6] > 0.5F ? 0.75F : 0.25F, v = Math.min(15.5F, b[7] * 16.0F) / 16.0F;
                // Corners: front (z0) 0-3 clockwise from top-left, back (z1) 4-7.
                float[][] c = {{b[0], b[1], b[2]}, {b[3], b[1], b[2]}, {b[3], b[4], b[2]}, {b[0], b[4], b[2]},
                        {b[0], b[1], b[5]}, {b[3], b[1], b[5]}, {b[3], b[4], b[5]}, {b[0], b[4], b[5]}};
                for (int f = 0; f < 6; f++) {
                    for (int i : FACES[f]) {
                        corner(out, m, nm, c[i], u, v, NORMALS[f][0], NORMALS[f][1], NORMALS[f][2], light, px);
                    }
                }
            }
        }

        private static void corner(VertexConsumer out, Matrix4f m, Matrix3f nm, float[] p, float u, float v, float nx, float ny,
                                   float nz, int light, float px) {
            out.m_252986_(m, p[0] * px, p[1] * px, p[2] * px).m_6122_(255, 255, 255, 255).m_7421_(u, v)
                    .m_86008_(OverlayTexture.f_118083_).m_85969_(light).m_252939_(nm, nx, ny, nz).m_5752_();
        }
    }
}
