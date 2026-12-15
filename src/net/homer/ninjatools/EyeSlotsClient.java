package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * Dojutsu slots on screen (EyeSlots): for a player with an ACTIVE slot eye, while they're drawn their head slot shows
 * the helmet we keep for them (so the vanilla armor layer draws it), and the Eyes layer draws each side of the face with
 * its own eye: the right half of the eye texture's face (u 8-12 on ShinobiCraft's 64x16 eye layout, model x -4..0) from
 * the right-slot eye, the left half (u 12-16, x 0..4) from the left one, head + hat faces like ShinobiCraft's
 * ModelDojutsu, full bright. A plucked side shows an empty dark socket on the face, and for yourself a dark edge on
 * that side of the screen.
 *
 * SRG names: f_35975_ Inventory.armor, m_150109_ getInventory, m_6844_ getItemBySlot, m_115326_ addLayer, m_117386_
 * getParentModel, f_102808_ head, m_104299_ translateAndRotate, m_85850_ last, m_252922_ pose, m_252943_ normal,
 * m_110473_ entityTranslucent, m_6299_ getBuffer, m_252986_ vertex, m_85950_ color, m_7421_ uv, m_86008_ overlayCoords,
 * m_85969_ uv2, m_252939_ normal, m_5752_ endVertex, m_41712_ ItemStack.of, m_20145_ isInvisible, m_280509_ fill.
 */
final class EyeSlotsClient {
    /** One player's slots as the server sent them. */
    record Eyes(ItemStack left, ItemStack right, int active, boolean missLeft, boolean missRight, ItemStack kept) {
    }

    private static final Map<Integer, Eyes> EYES = new HashMap<>();
    /** The active eye taken off the head while the player is drawn (put back in Post). */
    private static final Map<Integer, ItemStack> LIFTED = new HashMap<>();
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");

    private EyeSlotsClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class, EyeSlotsClient::onAddLayers);
        // LOWEST: only once nobody cancels the draw (ShinobiCraft cancels it for invisible players at NORMAL, and a
        // cancelled draw never gets a Post to put the eye back; 4.305.1).
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderPlayerEvent.Pre.class, EyeSlotsClient::onPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderPlayerEvent.Post.class, EyeSlotsClient::onPost);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, EyeSlotsClient::onGui);
    }

    /** NinjaNet.EyeSlotsFx. */
    static void update(int id, CompoundTag d) {
        ItemStack l = d.m_128441_("L") ? ItemStack.m_41712_(d.m_128469_("L")) : ItemStack.f_41583_;
        ItemStack r = d.m_128441_("R") ? ItemStack.m_41712_(d.m_128469_("R")) : ItemStack.f_41583_;
        ItemStack k = d.m_128441_("K") ? ItemStack.m_41712_(d.m_128469_("K")) : ItemStack.f_41583_;
        EYES.put(id, new Eyes(l, r, d.m_128451_("A"), d.m_128441_("ML"), d.m_128441_("MR"), k));
        if (Minecraft.m_91087_().f_91080_ != null) {
            NinjaToolsClient.eyesChanged();
        }
    }

    /** Your own slots (or none). */
    static Eyes mine() {
        Player p = Minecraft.m_91087_().f_91074_;
        return p == null ? null : EYES.get(p.m_19879_());
    }

    private static void onPre(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        Eyes e = EYES.get(p.m_19879_());
        if (e == null || e.active() == EyeSlots.NONE || LIFTED.containsKey(p.m_19879_())) {
            return;
        }
        LIFTED.put(p.m_19879_(), p.m_150109_().f_35975_.get(3));
        p.m_150109_().f_35975_.set(3, e.kept());
    }

    private static void onPost(RenderPlayerEvent.Post event) {
        Player p = event.getEntity();
        ItemStack eye = LIFTED.remove(p.m_19879_());
        if (eye != null) {
            p.m_150109_().f_35975_.set(3, eye);
        }
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            LivingEntityRenderer<?, ?> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer player) {
                player.m_115326_(new Layer(player));
            }
        }
    }

    private static final class Layer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Layer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                            float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
            Eyes e = EYES.get(player.m_19879_());
            if (e == null || player.m_20145_()) {
                return;
            }
            ItemStack activeEye = LIFTED.getOrDefault(player.m_19879_(), ItemStack.f_41583_);
            ItemStack left = e.active() == EyeSlots.LEFT ? activeEye : e.left();
            ItemStack right = e.active() == EyeSlots.RIGHT ? activeEye : e.right();
            boolean drawLeft = e.active() != EyeSlots.NONE && !left.m_41619_() || e.missLeft();
            boolean drawRight = e.active() != EyeSlots.NONE && !right.m_41619_() || e.missRight();
            if (!drawLeft && !drawRight) {
                return;
            }
            pose.m_85836_();
            try {
                m_117386_().f_102808_.m_104299_(pose);
                Matrix4f m = pose.m_85850_().m_252922_();
                Matrix3f n = pose.m_85850_().m_252943_();
                // Only while an eye is active: the inactive one is drawn too (both sides show their own eye).
                if (e.active() != EyeSlots.NONE) {
                    half(buffers, m, n, player, right, false);
                    half(buffers, m, n, player, left, true);
                }
                if (e.missRight() && right.m_41619_()) {
                    socket(buffers, m, n, false, light);
                }
                if (e.missLeft() && left.m_41619_()) {
                    socket(buffers, m, n, true, light);
                }
            } finally {
                pose.m_85849_();
            }
        }
    }

    /** One side of the face from this eye's texture: the head face and the hat face, full bright. */
    private static void half(MultiBufferSource buffers, Matrix4f m, Matrix3f n, Player player, ItemStack eye, boolean leftSide) {
        if (eye.m_41619_()) {
            return;
        }
        String tex;
        try {
            tex = eye.m_41720_().getArmorTexture(eye, player, EquipmentSlot.HEAD, null);
        } catch (RuntimeException ex) {
            return;
        }
        if (tex == null) {
            return;
        }
        VertexConsumer out = buffers.m_6299_(RenderType.m_110473_(new ResourceLocation(tex)));
        float x0 = leftSide ? 0.0F : -4.0F;
        float u0 = leftSide ? 12.0F : 8.0F;
        // ModelDojutsu's layers, front faces only: the head box (u 8-16, v 8-16, grown 0.01), the hat box (u 40-48, grown
        // 0.1) and the HIGHLIGHT plane in front (u 24-32, v 0-8, z -4.06: the irises/pupils, full bright).
        face(out, m, n, x0, x0 + 4.0F, -4.03F, u0, 8.0F, 1.0F, 1.0F, 1.0F, LightTexture.f_173040_);
        face(out, m, n, x0 * 1.03F, (x0 + 4.0F) * 1.03F, -4.13F, u0 + 32.0F, 8.0F, 1.0F, 1.0F, 1.0F, LightTexture.f_173040_);
        face(out, m, n, x0, x0 + 4.0F, -4.08F, u0 + 16.0F, 0.0F, 1.0F, 1.0F, 1.0F, LightTexture.f_173040_);
    }

    /** A front face strip x0..x1 (pixels, model space, y down) at depth z, texture u0..u0+4 / v0..v0+8 of a 64x16 layout. */
    private static void face(VertexConsumer out, Matrix4f m, Matrix3f n, float x0, float x1, float z, float u0, float v0, float r, float g,
                             float b, int light) {
        float s = 1.0F / 16.0F;
        float[][] q = {{x0, -8.0F, u0, v0}, {x1, -8.0F, u0 + 4.0F, v0}, {x1, 0.0F, u0 + 4.0F, v0 + 8.0F}, {x0, 0.0F, u0, v0 + 8.0F}};
        for (float[] v : q) {
            out.m_252986_(m, v[0] * s, v[1] * s, z * s).m_85950_(r, g, b, 1.0F).m_7421_(v[2] / 64.0F, v[3] / 16.0F)
                    .m_86008_(OverlayTexture.f_118083_).m_85969_(light).m_252939_(n, 0.0F, 0.0F, -1.0F).m_5752_();
        }
    }

    /** A plucked eye: a dark socket over where the skin's eye is (2x1 pixels, face row 4). */
    private static void socket(MultiBufferSource buffers, Matrix4f m, Matrix3f n, boolean leftSide, int light) {
        VertexConsumer out = buffers.m_6299_(RenderType.m_110473_(WHITE));
        float x0 = leftSide ? 1.0F : -3.0F;
        float s = 1.0F / 16.0F;
        float z = -4.02F * s;
        float[][] q = {{x0, -4.2F}, {x0 + 2.0F, -4.2F}, {x0 + 2.0F, -2.8F}, {x0, -2.8F}};
        for (float[] v : q) {
            out.m_252986_(m, v[0] * s, v[1] * s, z).m_85950_(0.08F, 0.02F, 0.02F, 1.0F).m_7421_(0.5F, 0.5F)
                    .m_86008_(OverlayTexture.f_118083_).m_85969_(light).m_252939_(n, 0.0F, 0.0F, -1.0F).m_5752_();
        }
    }

    /** Your own missing eye: a heavy dark edge on that side of the screen. */
    private static void onGui(RenderGuiEvent.Post event) {
        Eyes e = mine();
        if (e == null || !e.missLeft() && !e.missRight()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        int w = mc.m_91268_().m_85445_();
        int h = mc.m_91268_().m_85446_();
        int band = w * 45 / 100;
        int steps = 30;
        for (int i = 0; i < steps; i++) {
            float k = 1.0F - i / (float) steps;
            int a = (int) (235 * k * k);
            int x0 = band * i / steps;
            int x1 = band * (i + 1) / steps;
            if (e.missLeft()) {
                event.getGuiGraphics().m_280509_(x0, 0, x1, h, a << 24);
            }
            if (e.missRight()) {
                event.getGuiGraphics().m_280509_(w - x1, 0, w - x0, h, a << 24);
            }
        }
    }
}
