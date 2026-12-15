package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A lost arm (since 4.233 it stays lost, through death too, until Hashirama Cells grow a bandaged one): a draw in the black Chidori vs Rasengan clash (JutsuClash, the user's idea 2026-11-06, like the end of
 * Naruto and Sasuke's last fight) takes both players' main arm (the one that held the jutsu) for DURATION, or until
 * they die. The arm isn't drawn (NinjaToolsClient hides it, in first person too: NinjaNet.LostArms), and with one arm
 * your melee hits do half damage. Kept in the player's data (KEY = the game time it grows back); not copied on
 * respawn, so dying gives it back. Logged as "[ninjatools/lostarm]".
 *
 * SRG names: m_128356_ putLong, m_128454_ getLong, m_128473_ remove, m_46467_ getGameTime, m_7639_ getEntity,
 * m_7640_ getDirectEntity, m_8767_ sendParticles, m_6907_ players, m_20148_ getUUID.
 */
final class LostArm {
    static final String KEY = "ninjatools_lost_arm";
    /** Since 4.233: the arm stays lost (through death too: NinjaTools.onPlayerClone copies these) until Hashirama Cells. */
    private static final long DURATION = Long.MAX_VALUE / 4L;
    /** When it was lost (for the bleeding), and whether a Hashirama Cells arm (bandaged) grew in its place. */
    static final String LOST_AT = "ninjatools_lost_arm_at";
    static final String BANDAGED = "ninjatools_bandaged_arm";
    private static final float MELEE_SHARE = 0.5F;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.55F, 0.0F, 0.0F), 1.2F);
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/lostarm");

    private LostArm() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(LostArm::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(LostArm::onHurt);
        MinecraftForge.EVENT_BUS.addListener(LostArm::onLogin);
        // Dying gives the arm back (the key isn't copied to the new body): tell everyone, or their screens keep hiding it.
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> sync());
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> sync());
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> sync());
        MinecraftForge.EVENT_BUS.addListener(LostArm::onUseStart);
        MinecraftForge.EVENT_BUS.addListener(LostArm::onRightClickItem);
        MinecraftForge.EVENT_BUS.addListener(LostArm::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addListener(LostArm::onAttack);
    }

    /** The action bar line when something needs the lost arm (and why). */
    static void refuse(Player p, String what) {
        if (p instanceof ServerPlayer sp) {
            sp.m_5661_(Component.m_237113_("No arm: " + what).m_130940_(ChatFormatting.DARK_RED), true);
        }
    }

    /** No hand signs: ShinobiCraft's jutsus (cast by using a jutsu item, either hand) can't be started. */
    private static void onUseStart(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player p && !p.m_9236_().f_46443_ && lost(p) && event.getItem().m_41720_() instanceof net.narutomod.item.ItemJutsu.Base) {
            event.setCanceled(true);
            refuse(p, "you can't make hand signs");
        }
    }

    /** Nothing in the lost hand can be used, and no jutsu item in the other one either. */
    private static void onRightClickItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        Player p = event.getEntity();
        if (p.m_9236_().f_46443_ || !lost(p)) {
            return;
        }
        if (event.getItemStack().m_41720_() instanceof HashiramaCells) {
            return;
        }
        if (event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
            event.setCanceled(true);
            refuse(p, "that hand is gone");
        } else if (event.getItemStack().m_41720_() instanceof net.narutomod.item.ItemJutsu.Base) {
            event.setCanceled(true);
            refuse(p, "you can't make hand signs");
        }
    }

    private static void onRightClickBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        Player p = event.getEntity();
        if (!p.m_9236_().f_46443_ && lost(p) && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && !p.m_21205_().m_41619_()) {
            event.setCanceled(true);
        }
    }

    /** Weapons in the lost hand can't swing; bare fists (the arm you still have) still punch, at half damage. */
    private static void onAttack(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        Player p = event.getEntity();
        if (!p.m_9236_().f_46443_ && lost(p) && !p.m_21205_().m_41619_()) {
            event.setCanceled(true);
            refuse(p, "that hand is gone");
        }
    }

    static boolean lost(Player p) {
        return p.getPersistentData().m_128441_(KEY) && p.getPersistentData().m_128454_(KEY) > p.m_9236_().m_46467_();
    }

    static void take(ServerPlayer p) {
        p.getPersistentData().m_128356_(KEY, p.m_9236_().m_46467_() + DURATION);
        p.getPersistentData().m_128356_(LOST_AT, p.m_9236_().m_46467_());
        p.getPersistentData().m_128473_(BANDAGED);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(BLOOD, p.m_20185_(), p.m_20186_() + 1.4D, p.m_20189_(), 40, 0.3D, 0.3D, 0.3D, 0.0D);
        NinjaCombat.sound(p, SoundEvents.f_12314_, 1.0F, 0.6F);
        p.m_5661_(Component.m_237113_("YOUR ARM IS GONE").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        LOG.info("{} lost their arm (until Hashirama Cells)", p.m_7755_().getString());
        sync();
    }

    /** Hashirama Cells: a new arm, bandaged. */
    static void restore(ServerPlayer p) {
        p.getPersistentData().m_128473_(KEY);
        p.getPersistentData().m_128473_(LOST_AT);
        p.getPersistentData().m_128379_(BANDAGED, true);
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(net.minecraft.core.particles.ParticleTypes.f_123748_, p.m_20185_(), p.m_20186_() + 1.3D, p.m_20189_(), 20, 0.4D, 0.4D, 0.4D, 0.0D);
        NinjaCombat.sound(p, SoundEvents.f_144243_, 1.0F, 0.8F);
        p.m_5661_(Component.m_237113_("Hashirama's cells grow you a new arm").m_130940_(ChatFormatting.GREEN), true);
        LOG.info("{} grew a new arm from Hashirama Cells", p.m_7755_().getString());
        sync();
    }

    static boolean bandaged(Player p) {
        return p.getPersistentData().m_128471_(BANDAGED) && !lost(p);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !p.getPersistentData().m_128441_(KEY)) {
            return;
        }
        long left = p.getPersistentData().m_128454_(KEY) - p.m_9236_().m_46467_();
        long since = p.m_9236_().m_46467_() - p.getPersistentData().m_128454_(LOST_AT);
        if (left <= 0L) {
            p.getPersistentData().m_128473_(KEY);
            p.m_5661_(Component.m_237113_("Your arm has grown back.").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("{}'s arm grew back", p.m_7755_().getString());
            sync();
        } else if (since >= 0L && since < 100L && p.f_19797_ % 5 == 0) {
            // Bleeding for the first few seconds.
            ((ServerLevel) p.m_9236_()).m_8767_(BLOOD, p.m_20185_(), p.m_20186_() + 1.3D, p.m_20189_(), 3, 0.2D, 0.2D, 0.2D, 0.0D);
        }
    }

    /** One arm: half damage on your melee hits. */
    private static void onHurt(LivingHurtEvent event) {
        if (event.getSource().m_7639_() instanceof Player p && event.getSource().m_7640_() == p && lost(p)) {
            event.setAmount(event.getAmount() * MELEE_SHARE);
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        sync();
    }

    /** Who has lost an arm, to everyone. */
    static void sync() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        List<UUID> ids = new ArrayList<>();
        List<UUID> bandaged = new ArrayList<>();
        for (ServerPlayer p : server.m_6846_().m_11314_()) {
            if (lost(p)) {
                ids.add(p.m_20148_());
            } else if (bandaged(p)) {
                bandaged.add(p.m_20148_());
            }
        }
        for (ServerPlayer p : server.m_6846_().m_11314_()) {
            NinjaNet.lostArms(p, ids);
            NinjaNet.bandagedArms(p, bandaged);
        }
    }
}
