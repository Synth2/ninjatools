package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Baryon Mode on screen, in the cloak of the player's own tailed beast (tails count from the server, BaryonAura). The
 * other eight beasts' cloaks are the 1.12 Baryon Expansion addon's (ItemBaryon<Beast>Cloak models, imported as
 * models/imported/baryon_<beast>.json in their resting pose, textures baryon_<beast>.png; head, body and arms, full
 * bright). Kurama's is the 1.12 BorutoMod Addon's
 * (ItemBaryonCloak's 317-cube model, imported as models/imported/baryon_kurama.json, its texture baryon_kurama.png,
 * full bright) and Naruto Customizer's Baryon eyes on the face (baryon_kurama_eyes.png, a 64x16 head texture, just
 * outside the hat layer). The cloak's parts follow the player model's body and arms. Added as a layer to both player
 * renderers;
 * the server says who is in Baryon Mode (NinjaNet.BaryonAura).
 *
 * SRG names: m_115326_ addLayer, m_117386_ getParentModel, m_234338_ entityTranslucentEmissive, m_6299_ getBuffer,
 * m_85850_ last, m_252922_ pose, m_110473_ entityTranslucent, m_104315_ copyFrom, m_104301_ render, f_102808_ head,
 * f_102810_ body, f_102811_ rightArm, f_102812_ leftArm,
 * m_252943_ normal, m_252986_ vertex, m_85950_ color, m_7421_ uv, m_86008_ overlayCoords, m_85969_ uv2, m_252939_
 * normal, m_5752_ endVertex, m_19879_ getId, f_118083_ NO_OVERLAY.
 */
final class BaryonClient {
    private static final ResourceLocation CLOAK_TEX = new ResourceLocation("ninjatools", "textures/entity/baryon_kurama.png");
    private static final ResourceLocation EYES_TEX = new ResourceLocation("ninjatools", "textures/entity/baryon_kurama_eyes.png");
    private static ImportedModel cloak;
    private static boolean cloakTried;
    /** Tails count to the Baryon Expansion cloak name, 1 (Shukaku) to 8 (Gyuki). */
    private static final String[] BEASTS = {"", "shukaku", "matatabi", "isobu", "songoku", "kokou", "saiken", "choumei", "gyuki"};
    private static final Map<Integer, ImportedModel> BEAST_CLOAKS = new HashMap<>();
    private static final Map<Integer, Integer> TAILS = new HashMap<>();
    private static net.minecraft.client.model.geom.ModelPart eyes;
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final Map<Integer, Integer> ACTIVE = new HashMap<>();

    private BaryonClient() {
    }

    /** Whether this player is in Baryon Mode, as far as this client knows (its aura is on). */
    static boolean active(net.minecraft.world.entity.Entity e) {
        return ACTIVE.containsKey(e.m_19879_());
    }

    static void init(IEventBus modBus) {
        NinjaCombat.clientBaryon = BaryonClient::active;
        modBus.addListener(EventPriority.NORMAL, false, EntityRenderersEvent.AddLayers.class, BaryonClient::onAddLayers);
        MinecraftForge.EVENT_BUS.addListener(BaryonClient::onClientTick);
    }

    /** From the server: ticks 0 takes it off. */
    static void set(int entity, int ticks, int tails) {
        if (ticks <= 0) {
            ACTIVE.remove(entity);
            TAILS.remove(entity);
        } else {
            ACTIVE.put(entity, ticks);
            TAILS.put(entity, tails);
        }
    }

    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            LivingEntityRenderer<?, ?> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer player) {
                player.m_115326_(new Aura(player));
            }
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) {
            return;
        }
        if (Minecraft.m_91087_().f_91073_ == null) {
            ACTIVE.clear();
            return;
        }
        Iterator<Map.Entry<Integer, Integer>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Integer> e = it.next();
            if (e.getValue() <= 1) {
                it.remove();
            } else {
                e.setValue(e.getValue() - 1);
            }
        }
    }

    private static final class Aura extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Aura(PlayerRenderer parent) {
            super(parent);
        }

        @Override
        public void m_6494_(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                            float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
            if (!ACTIVE.containsKey(player.m_19879_())) {
                return;
            }
            int tails = TAILS.getOrDefault(player.m_19879_(), 9);
            if (tails >= 1 && tails < BEASTS.length) {
                beastCloak(tails, pose, buffers, m_117386_());
            } else {
                cloak(pose, buffers, m_117386_());
            }
        }
    }

    /** Kurama's Baryon cloak on the body and arms, posed like them, and the Baryon eyes on the face. */
    private static void cloak(PoseStack pose, MultiBufferSource buffers, PlayerModel<AbstractClientPlayer> model) {
        if (!cloakTried) {
            cloakTried = true;
            cloak = ImportedModel.load("baryon_kurama");
            eyes = ImportedModel.box(0, 0, -4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, 0.55F, 64.0F, 16.0F);
        }
        if (cloak != null) {
            VertexConsumer out = buffers.m_6299_(RenderType.m_110473_(CLOAK_TEX));
            draw(cloak, "Body", model.f_102810_, pose, out);
            draw(cloak, "RightArm", model.f_102811_, pose, out);
            draw(cloak, "LeftArm", model.f_102812_, pose, out);
        }
        eyes.m_104315_(model.f_102808_);
        eyes.m_104301_(pose, buffers.m_6299_(RenderType.m_110473_(EYES_TEX)), FULL_BRIGHT, OverlayTexture.f_118083_);
    }

    /** One of the other eight beasts' Baryon cloaks (no eyes: Baryon Expansion drew none). */
    private static void beastCloak(int tails, PoseStack pose, MultiBufferSource buffers, PlayerModel<AbstractClientPlayer> model) {
        ImportedModel m = BEAST_CLOAKS.computeIfAbsent(tails, t -> ImportedModel.load("baryon_" + BEASTS[t]));
        if (m == null) {
            return;
        }
        VertexConsumer out = buffers.m_6299_(RenderType.m_110473_(new ResourceLocation("ninjatools", "textures/entity/baryon_" + BEASTS[tails] + ".png")));
        m.draw("field_78116_c", model.f_102808_, pose, out, FULL_BRIGHT);
        m.draw("field_78115_e", model.f_102810_, pose, out, FULL_BRIGHT);
        m.draw("field_178723_h", model.f_102811_, pose, out, FULL_BRIGHT);
        m.draw("field_178724_i", model.f_102812_, pose, out, FULL_BRIGHT);
    }

    private static void draw(ImportedModel m, String name, net.minecraft.client.model.geom.ModelPart like, PoseStack pose,
                             VertexConsumer out) {
        net.minecraft.client.model.geom.ModelPart part = m.parts.get(name);
        if (part != null) {
            part.m_104315_(like);
            part.m_104301_(pose, out, FULL_BRIGHT, OverlayTexture.f_118083_);
        }
    }
}
