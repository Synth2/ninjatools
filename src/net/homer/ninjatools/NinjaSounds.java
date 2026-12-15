package net.homer.ninjatools;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.narutomod.entity.EntitySusanooClothed;
import net.narutomod.entity.EntitySusanooSkeleton;
import net.narutomod.entity.EntitySusanooWinged;
import net.narutomod.item.ItemEightGates;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Naruto sound effects ShinobiCraft doesn't have, from NYDO (another Naruto mod the user has installed;
 * res/assets/ninjatools/sounds/nydo). Played by the moves that use them, and by a watcher (every 5 ticks) for things
 * ShinobiCraft starts itself: your Susanoo growing a stage (skeleton, clothed, Perfect), Kurama's cloak coming on, and the
 * eighth gate opening. Logged as "[ninjatools/sounds]".
 *
 * SRG names: m_262824_ SoundEvent.createVariableRangeEvent, m_6263_ playSound, m_6330_ playNotifySound, m_20202_
 * getVehicle, f_19797_ tickCount.
 */
final class NinjaSounds {
    static final SoundEvent FLYING_THUNDER_GOD = of("flying_thunder_god");
    static final SoundEvent KCM_ACTIVATE = of("kcm_activate");
    static final SoundEvent EIGHT_GATES = of("eight_gates_release");
    static final SoundEvent MANGEKYO_ACTIVATE = of("mangekyo_activate");
    static final SoundEvent RINNEGAN_OPEN = of("rinnegan_open");
    static final SoundEvent SHARINGAN_REVEAL = of("sharingan_reveal");
    static final SoundEvent TSUKUYOMI = of("tsukuyomi");
    static final SoundEvent SUSANOO_SKELETON = of("susanoo_skeleton");
    static final SoundEvent SUSANOO_COMPLETE = of("susanoo_complete");
    static final SoundEvent SUSANOO_PERFECT = of("susanoo_perfect");
    static final SoundEvent SUSANOO_ATTACK = of("susanoo_attack");
    static final SoundEvent SUSANOO_ATTACK2 = of("susanoo_attack2");
    static final SoundEvent SUSANOO_RIB = of("susanoo_rib");
    static final SoundEvent SUSANOO_IMPACT = of("susanoo_impact");
    static final SoundEvent URA_RENGE = of("ura_renge");
    private static final Logger LOG = LogManager.getLogger("ninjatools/sounds");

    private record Seen(int susanoo, boolean cloak, boolean eighthGate) {
    }

    private static final Map<UUID, Seen> SEEN = new HashMap<>();

    private NinjaSounds() {
    }

    private static SoundEvent of(String name) {
        return SoundEvent.m_262824_(new ResourceLocation("ninjatools", name));
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(NinjaSounds::onPlayerTick);
    }

    /** At this entity, for everyone around. */
    static void at(Entity e, SoundEvent sound, float volume, float pitch) {
        e.m_9236_().m_6263_(null, e.m_20185_(), e.m_20186_() + e.m_20206_() * 0.5D, e.m_20189_(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    static void at(Entity in, Vec3 at, SoundEvent sound, float volume, float pitch) {
        in.m_9236_().m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** Where you are now for everyone, and for you wherever you end up (a teleport right after). */
    static void both(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.m_9236_().m_6263_(p, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), sound, SoundSource.PLAYERS, volume, pitch);
        p.m_6330_(sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static int susanooStage(Player p) {
        Entity v = p.m_20202_();
        return v instanceof EntitySusanooWinged.EntityCustom ? 3 : v instanceof EntitySusanooClothed.EntityCustom ? 2
                : v instanceof EntitySusanooSkeleton.EntityCustom ? 1 : 0;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase != TickEvent.Phase.END || p.m_9236_().f_46443_ || p.f_19797_ % 5 != 0) {
            return;
        }
        int stage = susanooStage(p);
        boolean cloak = Kits.cloak(p);
        boolean eighth;
        try {
            eighth = ItemEightGates.getGatesOpened(p) >= 8;
        } catch (RuntimeException ex) {
            eighth = false;
        }
        Seen now = new Seen(stage, cloak, eighth);
        Seen was = SEEN.put(p.m_20148_(), now);
        if (was == null) {
            return;
        }
        if (stage > was.susanoo()) {
            at(p, stage == 3 ? SUSANOO_PERFECT : stage == 2 ? SUSANOO_COMPLETE : SUSANOO_SKELETON, 3.0F, 1.0F);
            LOG.info("{}: Susanoo stage {} -> {}", p.m_7755_().getString(), was.susanoo(), stage);
        }
        if (cloak && !was.cloak()) {
            at(p, KCM_ACTIVATE, 2.5F, 1.0F);
            LOG.info("{}: cloak on", p.m_7755_().getString());
        }
        if (eighth && !was.eighthGate()) {
            at(p, EIGHT_GATES, 3.0F, 1.0F);
            LOG.info("{}: eighth gate open", p.m_7755_().getString());
        }
    }
}
