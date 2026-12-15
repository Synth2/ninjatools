package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.narutomod.item.ItemSageStaff;
import net.narutomod.item.ItemSenjutsu;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The shakujo (ShinobiCraft's Sage Staff, which the Rinne Sharingan hands out) seals jutsu on hit (user 2026-11-16,
 * picked from what it does in the story - the Truth-Seeking Balls' Yin-Yang power erases ninjutsu): a staff hit or its
 * Black Receiver rod seals the target's chakra for SEAL_TICKS (NinjaCombat.sealChakra: chakra held at zero, jutsu
 * items dead - the same seal as Gentle Fist / Five Elements Seal). Sage chakra gets through, as in the story: anyone in
 * Sage Mode or Six Paths Sage Mode is not sealed. Rods are marked when they're fired from the staff (ROD_TAG).
 * Logged as "[ninjatools/shakujo]".
 *
 * SRG names: m_7640_ getDirectEntity, m_7639_ getEntity, m_19749_ Projectile.getOwner, m_21205_ getMainHandItem,
 * m_41720_ getItem, m_19880_ getTags, m_20049_ addTag, m_7755_ getName, m_5661_ displayClientMessage.
 */
final class Shakujo {
    private static final long SEAL_TICKS = 160L;
    private static final String ROD_TAG = "ninjatools_shakujo_rod";
    private static final Logger LOG = LogManager.getLogger("ninjatools/shakujo");

    private Shakujo() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Shakujo::onJoin);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, LivingHurtEvent.class, Shakujo::onHurt);
    }

    private static boolean staff(Entity e) {
        return e instanceof LivingEntity l && l.m_21205_().m_41720_() == ItemSageStaff.block();
    }

    /** The staff's rod (its right-click shot) is a Black Receiver arrow: mark it as the staff's when it's fired. */
    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().f_46443_ && event.getEntity() instanceof net.narutomod.item.ItemBlackReceiver.EntityArrowCustom rod
                && staff(rod.m_19749_())) {
            rod.m_20049_(ROD_TAG);
        }
    }

    private static void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        Entity direct = event.getSource().m_7640_(), owner = event.getSource().m_7639_();
        if (target.m_9236_().f_46443_ || owner == null || owner == target) {
            return;
        }
        boolean melee = direct == owner && staff(owner);
        boolean rod = direct != null && direct.m_19880_().contains(ROD_TAG);
        if (!melee && !rod) {
            return;
        }
        if (target instanceof Player tp && sage(tp)) {
            LOG.info("{}'s shakujo hit {}: sage chakra, not sealed", owner.m_7755_().getString(), target.m_7755_().getString());
            return;
        }
        NinjaCombat.sealChakra(target, SEAL_TICKS);
        if (target instanceof ServerPlayer tp) {
            tp.m_5661_(Component.m_237113_("Your jutsu are sealed by the shakujo!").m_130940_(ChatFormatting.DARK_PURPLE), true);
        }
        LOG.info("{}'s shakujo ({}) sealed {} for {} ticks", owner.m_7755_().getString(), melee ? "staff" : "rod",
                target.m_7755_().getString(), SEAL_TICKS);
    }

    private static boolean sage(Player p) {
        try {
            return ItemSenjutsu.isSageModeActivated(p) || SixPaths.active(p);
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
