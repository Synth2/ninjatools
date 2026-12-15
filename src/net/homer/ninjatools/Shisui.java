package net.homer.ninjatools;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.narutomod.Chakra;
import net.narutomod.entity.EntitySusanooBase;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Vector3f;

/**
 * Shisui of the Body Flicker, all wearing his Mangekyo:
 * - Flicker Charges: the Body Flicker key spends one of 3 charges (FLICKER_CHARGE each back), with a target or without
 *   (a short jump where you look); each leaves an afterimage, dodges for a moment and makes mobs lose you.
 * - Flicker Strike (Jutsu 1): vanish, hit from behind, up to 3 presses in a row; the third launches them.
 * - Whisper (sneak + Jutsu 1): through eye contact the target walks to where you're looking and can't attack.
 * - Kotoamatsukami takes a WIND_UP stare: looking away or hitting you stops it, and the meter stays.
 * - His Susanoo holds a green blade in each hand, kept like Itachi's gear (NinjaToolsClient.itachiGear puts them back on
 *   the client) and swings like Madara's (MadaraSusanoo).
 * Logged as "[ninjatools/shisui]".
 *
 * SRG names: m_9780_ teleport (relative), m_45756_ noCollision, m_19907_ pick, m_82450_ getLocation, m_21573_ getNavigation,
 * m_26519_ moveTo, m_26573_ stop, m_6710_ setTarget, m_5448_ getTarget, m_269075_ playerAttack,
 * f_20916_ hurtTime, m_6047_ isCrouching, m_7639_ getEntity (source).
 */
final class Shisui {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "ninjatools");
    static final RegistryObject<Item> BLADE = ITEMS.register("shisui_blade", () -> new Item(new Item.Properties()));

    private static final Logger LOG = LogManager.getLogger("ninjatools/shisui");
    private static final int MAX_CHARGES = 3;
    private static final long FLICKER_CHARGE = 40L;
    /** The no-target flicker: where you look, this far (was 8: "WHY WOULD I WANT A 8 BLOCK JUMP"). */
    private static final double FLICKER_DISTANCE = 40.0D;
    private static final long FLICKER_DODGE = 6L;
    private static final double LOSE_RANGE = 16.0D;
    private static final double STRIKE_RANGE = 16.0D;
    private static final int STRIKES = 3;
    private static final long STRIKE_WINDOW = 40L;
    private static final long STRIKE_COOLDOWN = 120L;
    private static final double STRIKE_CHAKRA = 0.03D;
    private static final double WHISPER_RANGE = 16.0D;
    private static final double WHISPER_SPOT = 24.0D;
    private static final int WHISPER_TICKS = 60;
    private static final long WHISPER_COOLDOWN = 500L;
    private static final double WHISPER_CHAKRA = 0.15D;
    private static final double WHISPER_WALK = 0.2D;
    private static final int WIND_UP = 40;
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.85F, 0.05F, 0.05F), 1.0F);

    private static final Map<UUID, Charges> CHARGES = new HashMap<>();
    private static final List<Whisper> WHISPERS = new ArrayList<>();
    private static final List<Stare> STARES = new ArrayList<>();

    private Shisui() {
    }

    private static final class Charges {
        int left = MAX_CHARGES;
        long nextAt;
        int strikes;
        long strikeUntil;
        long strikeReadyAt;
        long whisperReadyAt;
    }

    private static final class Whisper {
        final LivingEntity target;
        final Vec3 spot;
        int left = WHISPER_TICKS;

        Whisper(LivingEntity target, Vec3 spot) {
            this.target = target;
            this.spot = spot;
        }
    }

    private static final class Stare {
        final ServerPlayer caster;
        final LivingEntity target;
        int age;

        Stare(ServerPlayer caster, LivingEntity target) {
            this.caster = caster;
            this.target = target;
        }
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Shisui::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(Shisui::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Shisui::onLivingAttack);
    }

    private static Charges charges(Player p) {
        return CHARGES.computeIfAbsent(p.m_20148_(), id -> new Charges());
    }

    static EntitySusanooBase susanoo(LivingEntity e) {
        return ShisuiMangekyo.wearing(e) && e.m_20202_() instanceof EntitySusanooBase s ? s : null;
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.m_9236_().f_46443_ || !ShisuiMangekyo.wearing(event.player)) {
            return;
        }
        Charges c = charges(event.player);
        long now = event.player.m_9236_().m_46467_();
        if (c.left < MAX_CHARGES && now >= c.nextAt) {
            c.left++;
            c.nextAt = now + FLICKER_CHARGE;
            ((ServerPlayer) event.player).m_5661_(bar(c), true);
        }
        EntitySusanooBase sus = susanoo(event.player);
        if (sus != null) {
            for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                if (sus.m_6844_(slot).m_41720_() != BLADE.get()) {
                    sus.m_8061_(slot, new ItemStack(BLADE.get()));
                }
            }
        }
    }

    private static Component bar(Charges c) {
        return Component.m_237113_("Flicker " + "#".repeat(c.left) + "-".repeat(MAX_CHARGES - c.left)).m_130940_(ChatFormatting.GREEN);
    }

    // ---- Flicker Charges ---------------------------------------------------------------------------------

    /** Takes a charge if there is one (false = none left, told so), with the afterimage and the dodge. */
    static boolean spend(ServerPlayer p) {
        Charges c = charges(p);
        if (c.left <= 0) {
            p.m_5661_(bar(c), true);
            return false;
        }
        if (c.left == MAX_CHARGES) {
            c.nextAt = p.m_9236_().m_46467_() + FLICKER_CHARGE;
        }
        c.left--;
        p.m_5661_(bar(c), true);
        NinjaCombat.dodge(p, FLICKER_DODGE);
        ServerLevel level = p.m_284548_();
        level.m_8767_(ParticleTypes.f_123759_, p.m_20185_(), p.m_20186_() + 1.0D, p.m_20189_(), 8, 0.3D, 0.5D, 0.3D, 0.02D);
        for (Mob mob : level.m_45976_(Mob.class, new AABB(p.m_20182_(), p.m_20182_()).m_82400_(LOSE_RANGE))) {
            if (mob.m_5448_() == p) {
                mob.m_6710_(null);
            }
        }
        return true;
    }

    /** No target: a flicker up to FLICKER_DISTANCE where you look, stopping at walls, keeping your camera and speed. */
    static void jump(ServerPlayer p) {
        Vec3 look = p.m_20154_();
        // Level or up only (aiming down too made it hit the ground at your feet: 6 of 14 went nowhere, "sometimes i
        // press and it doesnt tp me at all"); it climbs up to 2 blocks over bumps on the way.
        Vec3 dir = new Vec3(look.f_82479_, Math.max(0.0D, look.f_82480_), look.f_82481_).m_82541_();
        double went = 0.0D;
        double lift = 0.0D;
        for (double d = 0.5D; d <= FLICKER_DISTANCE; d += 0.5D) {
            Vec3 by = dir.m_82490_(d);
            boolean free = false;
            for (double up = lift; up <= lift + 2.0D; up += 1.0D) {
                if (p.m_9236_().m_45756_(p, p.m_20191_().m_82386_(by.f_82479_, by.f_82480_ + up, by.f_82481_))) {
                    lift = up;
                    free = true;
                    break;
                }
            }
            if (!free) {
                break;
            }
            went = d;
        }
        if (went < 1.0D) {
            // Nowhere to go: no charge spent.
            return;
        }
        if (!spend(p)) {
            return;
        }
        Vec3 by = dir.m_82490_(went).m_82520_(0.0D, lift, 0.0D);
        Vec3 to = p.m_20182_().m_82549_(by);
        TeleportWatch.note(p, "Shisui flicker jump", p.m_20182_(), to);
        NinjaNet.flickerVanish(p);
        // The position is ABSOLUTE on the server (the relative flags only shape the client's packet): passing the
        // offset sent you to the world's centre, 180 blocks away ("RANDOMLY TELEPORTED ME, VERYYY FAR AWAY").
        // Rotation too is ABSOLUTE on the server: pass your own (0, 0 snapped your camera: "WHY DOES IT STILL FLIP MY CAMERA").
        p.f_8906_.m_9780_(to.f_82479_, to.f_82480_, to.f_82481_, p.m_146908_(), p.m_146909_(), EnumSet.allOf(RelativeMovement.class));
        NinjaNet.flickerAppear(p);
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.0F, 1.6F);
    }

    // ---- Flicker Strike ----------------------------------------------------------------------------------

    private static void strike(ServerPlayer p) {
        Charges c = charges(p);
        long now = p.m_9236_().m_46467_();
        boolean going = c.strikes > 0 && now <= c.strikeUntil;
        if (!going) {
            if (now < c.strikeReadyAt) {
                p.m_5661_(Component.m_237113_("Flicker Strike: " + (c.strikeReadyAt - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
                return;
            }
            c.strikes = 0;
        }
        LivingEntity target = NinjaCombat.findTarget(p, STRIKE_RANGE);
        if (target == null) {
            target = NinjaCombat.nearestEnemy(p, STRIKE_RANGE);
        }
        if (target == null) {
            p.m_5661_(Component.m_237113_("Flicker Strike: no one close enough").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!chakra.consume(chakra.getMax() * STRIKE_CHAKRA)) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.RED), true);
            return;
        }
        if (!NinjaCombat.appearBeside(p, target, true)) {
            return;
        }
        c.strikes++;
        c.strikeUntil = now + STRIKE_WINDOW;
        target.f_19802_ = 0;
        target.m_6469_(p.m_269291_().m_269075_(p), NinjaCombat.moveAttack(p));
        p.m_9236_().m_6263_(null, p.m_20185_(), p.m_20186_(), p.m_20189_(), SoundEvents.f_12317_, SoundSource.PLAYERS, 1.0F, 1.3F);
        if (c.strikes >= STRIKES) {
            NinjaCombat.freeze(target, 3, new Vec3(0.0D, 1.3D, 0.0D));
            NinjaCombat.trackLaunch(p, target);
            c.strikes = 0;
            c.strikeReadyAt = now + STRIKE_COOLDOWN;
            Cooldowns.startFixed(p, "Flicker Strike", STRIKE_COOLDOWN);
        } else {
            NinjaCombat.freeze(target, 8, Vec3.f_82478_);
        }
        LOG.info("{} flicker strike on {}", p.m_7755_().getString(), target.m_7755_().getString());
    }

    /** Jutsu 1, on release. */
    static void key(ServerPlayer p) {
        if (p.m_6047_()) {
            whisper(p);
        } else {
            strike(p);
        }
    }

    // ---- Whisper -----------------------------------------------------------------------------------------

    private static void whisper(ServerPlayer p) {
        Charges c = charges(p);
        long now = p.m_9236_().m_46467_();
        if (now < c.whisperReadyAt) {
            p.m_5661_(Component.m_237113_("Whisper: " + (c.whisperReadyAt - now + 19) / 20 + "s").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        LivingEntity target = NinjaCombat.findTarget(p, WHISPER_RANGE);
        if (target == null || !Kotoamatsukami.eyeContact(p, target)) {
            p.m_5661_(Component.m_237113_("Whisper: they have to look into your eyes").m_130940_(ChatFormatting.GRAY), true);
            return;
        }
        Chakra.PathwayPlayer chakra = Chakra.pathway(p);
        if (!chakra.consume(chakra.getMax() * WHISPER_CHAKRA)) {
            p.m_5661_(Component.m_237113_("Not enough chakra").m_130940_(ChatFormatting.RED), true);
            return;
        }
        c.whisperReadyAt = now + WHISPER_COOLDOWN;
        Cooldowns.startFixed(p, "Whisper", WHISPER_COOLDOWN);
        Vec3 spot = p.m_19907_(WHISPER_SPOT, 1.0F, false).m_82450_();
        WHISPERS.add(new Whisper(target, spot));
        p.m_5661_(Component.m_237113_("WHISPER").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        LOG.info("{} whispered to {}", p.m_7755_().getString(), target.m_7755_().getString());
    }

    private static void onLivingAttack(LivingAttackEvent event) {
        if (!(event.getSource().m_7639_() instanceof LivingEntity attacker)) {
            return;
        }
        for (Whisper w : WHISPERS) {
            if (w.target == attacker) {
                event.setCanceled(true);
                return;
            }
        }
    }

    private static boolean tickWhisper(Whisper w) {
        LivingEntity t = w.target;
        if (--w.left <= 0 || !t.m_6084_()) {
            return true;
        }
        if (t instanceof Mob mob) {
            mob.m_6710_(null);
            if (w.left % 10 == 0) {
                mob.m_21573_().m_26519_(w.spot.f_82479_, w.spot.f_82480_, w.spot.f_82481_, 1.0D);
            }
        } else {
            Vec3 to = w.spot.m_82546_(t.m_20182_());
            Vec3 flat = new Vec3(to.f_82479_, 0.0D, to.f_82481_);
            if (flat.m_82556_() > 1.0D) {
                Vec3 walk = flat.m_82541_().m_82490_(WHISPER_WALK);
                t.m_20334_(walk.f_82479_, t.m_20184_().f_82480_, walk.f_82481_);
                t.f_19864_ = true;
            }
        }
        ((ServerLevel) t.m_9236_()).m_8767_(RED, t.m_20185_(), t.m_20188_(), t.m_20189_(), 2, 0.2D, 0.1D, 0.2D, 0.0D);
        return false;
    }

    // ---- Kotoamatsukami ----------------------------------------------------------------------------------

    /** The stare starts (false = no eye contact now); the meter goes only if it lands. */
    static boolean stare(ServerPlayer p, LivingEntity target) {
        if (!Kotoamatsukami.eyeContact(p, target)) {
            p.m_5661_(Component.m_237113_("Kotoamatsukami: they have to look into your eyes").m_130940_(ChatFormatting.GRAY), true);
            return false;
        }
        for (Stare s : STARES) {
            if (s.caster == p) {
                return false;
            }
        }
        STARES.add(new Stare(p, target));
        p.m_7292_(new MobEffectInstance(MobEffects.f_19597_, WIND_UP, 4, false, false));
        p.m_5661_(Component.m_237113_("KOTOAMATSUKAMI...").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        if (target instanceof ServerPlayer t) {
            t.m_5661_(Component.m_237113_("Don't look into his eyes!").m_130944_(ChatFormatting.DARK_RED, ChatFormatting.BOLD), true);
        }
        return true;
    }

    private static boolean tickStare(Stare s) {
        s.age++;
        ServerLevel level = s.caster.m_284548_();
        boolean hit = s.caster.f_20916_ > 0;
        if (!s.caster.m_6084_() || !s.target.m_6084_() || hit || !Kotoamatsukami.eyeContact(s.caster, s.target)) {
            s.caster.m_21195_(MobEffects.f_19597_);
            s.caster.m_5661_(Component.m_237113_(hit ? "Kotoamatsukami: broken off" : "Kotoamatsukami: they looked away").m_130940_(ChatFormatting.GRAY), true);
            LOG.info("stare broken at {} ticks, hit {}", s.age, hit);
            return true;
        }
        Vec3 from = s.caster.m_146892_();
        Vec3 to = s.target.m_146892_().m_82546_(from);
        double a = s.age * 0.7D;
        for (int i = 0; i < 3; i++) {
            Vec3 at = from.m_82549_(to.m_82490_((s.age % 10 + i * 3.3D) / 10.0D % 1.0D));
            level.m_8767_(RED, at.f_82479_ + Math.cos(a + i) * 0.2D, at.f_82480_ + Math.sin(a + i) * 0.2D, at.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (s.age < WIND_UP) {
            return false;
        }
        if (Kotoamatsukami.cast(s.caster, s.target)) {
            NinjaCombat.spendMeter(s.caster);
            level.m_8767_(ParticleTypes.f_123747_, s.target.m_20185_(), s.target.m_20188_(), s.target.m_20189_(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
            NinjaNet.shake(s.caster, 2.0F);
        }
        return true;
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            WHISPERS.removeIf(Shisui::tickWhisper);
            STARES.removeIf(Shisui::tickStare);
        }
    }
}
