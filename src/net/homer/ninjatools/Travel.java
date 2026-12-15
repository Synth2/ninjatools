package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The Travel menu (NinjaToolsClient.TravelScreen -> NinjaNet.TRAVEL with the place's index). One way home for every
 * trip: leaving the normal world for any of our places saves where you were (HOME_TAG); "Home" takes you back there.
 * The moon's Tenseigan key (the only way to the moon) and the Falls of Truth use the same home. Logged as "[ninjatools/travel]".
 *
 * SRG names: m_129880_ getLevel, m_129783_ overworld, m_220360_ getSharedSpawnPos, m_8999_ teleportTo, m_46472_ dimension,
 * m_128469_ getCompound, m_128441_ contains, m_128461_ getString, m_128459_ getDouble, m_128473_ remove, m_128365_ put.
 */
final class Travel {
    static final String[] PLACES = {"Home", "World Spawn", "Falls of Truth", "Tailed Beast Temple", "Chunin Arena"};
    static final String[] INFO = {
            "Back to where you were before your trip", "The overworld's spawn point",
            "The island with the falls; meditate on the rock to face yourself", "Inside the mountain, behind the falls",
            "The Chunin Exam finals arena"};
    /** The moon is not on the menu: only the Tenseigan's Dimension key goes there (Moon.key; user, 4.287.0). */
    static final int HOME = 0, SPAWN = 1, FALLS = 2, TEMPLE = 3, ARENA = 4;
    private static final String HOME_TAG = "ninjatools_travel_home";
    /** Where 4.96-4.99 kept the way home; still read so nobody gets stranded. */
    private static final String[] OLD_TAGS = {"ninjatools_moon_home", "ninjatools_falls_home"};
    private static final Logger LOG = LogManager.getLogger("ninjatools/travel");

    private Travel() {
    }

    /** One of our own places (not the world you came from). */
    static boolean away(Level level) {
        ResourceKey<Level> d = level.m_46472_();
        return d == FallsOfTruth.FALLS || d == Moon.MOON || d == Moon.HOLLOW || d == ChuninArena.ARENA;
    }

    static void go(ServerPlayer p, int place) {
        if (place < 0 || place >= PLACES.length) {
            return;
        }
        LOG.info("{} travels to {} from {}", p.m_7755_().getString(), PLACES[place], p.m_9236_().m_46472_().m_135782_());
        flash(p);
        if (place == HOME) {
            goHome(p);
        } else if (place == SPAWN) {
            p.getPersistentData().m_128473_(HOME_TAG);
            toSpawn(p);
        } else {
            saveHome(p);
            switch (place) {
                case FALLS -> FallsOfTruth.arrive(p);
                case TEMPLE -> FallsOfTruth.toTemple(p);
                default -> ChuninArena.arrive(p);
            }
        }
        flash(p);
    }

    /** Remember where you are, unless you're already somewhere of ours (then the old home stays). */
    static void saveHome(ServerPlayer p) {
        if (away(p.m_9236_())) {
            return;
        }
        CompoundTag home = new CompoundTag();
        home.m_128359_("dim", p.m_9236_().m_46472_().m_135782_().toString());
        home.m_128347_("x", p.m_20185_());
        home.m_128347_("y", p.m_20186_());
        home.m_128347_("z", p.m_20189_());
        p.getPersistentData().m_128365_(HOME_TAG, home);
    }

    static void goHome(ServerPlayer p) {
        MinecraftServer server = p.m_20194_();
        CompoundTag data = p.getPersistentData();
        CompoundTag home = data.m_128469_(HOME_TAG);
        for (String old : OLD_TAGS) {
            if (!home.m_128441_("dim")) {
                home = data.m_128469_(old);
            }
            data.m_128473_(old);
        }
        data.m_128473_(HOME_TAG);
        ServerLevel level = home.m_128441_("dim")
                ? server.m_129880_(ResourceKey.m_135785_(Registries.f_256858_, new ResourceLocation(home.m_128461_("dim"))))
                : null;
        if (level == null) {
            toSpawn(p);
        } else {
            p.m_8999_(level, home.m_128459_("x"), home.m_128459_("y"), home.m_128459_("z"), p.m_146908_(), p.m_146909_());
        }
        p.m_5661_(Component.m_237113_("Back home").m_130940_(ChatFormatting.AQUA), true);
    }

    private static void toSpawn(ServerPlayer p) {
        ServerLevel level = p.m_20194_().m_129783_();
        BlockPos spawn = level.m_220360_();
        p.m_8999_(level, spawn.m_123341_() + 0.5D, spawn.m_123342_(), spawn.m_123343_() + 0.5D, p.m_146908_(), p.m_146909_());
    }

    static void flash(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.m_9236_();
        level.m_8767_(ParticleTypes.f_123810_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 40, 0.4D, 0.9D, 0.4D, 0.2D);
        level.m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_11852_, SoundSource.PLAYERS, 0.8F, 1.2F);
    }
}
