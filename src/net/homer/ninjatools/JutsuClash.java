package net.homer.ninjatools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.narutomod.CustomAnimations;
import net.narutomod.entity.EntityChidori;
import net.narutomod.entity.EntityRasengan;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Jutsu clash: two players with a Rasengan or Chidori out who meet (one's jutsu about to hit the other, or both close
 * and facing each other) lock into a struggle instead of hitting. Both are held in place facing each other while the
 * two jutsus grind at the middle; mash M1 (NinjaNet.MASH, the client cancels normal attacks while NinjaNet.Struggle is
 * on) to push. When time is up whoever mashed more blasts the other away; a close result knocks both back. Both
 * jutsus are spent. The jutsus' own hitboxes don't matter: the clash starts before they touch.
 *
 * Both lean into it (ninjatools:clash_push). Chidori against Rasengan is the Valley of the End: a dome grows around
 * the clash, lightning on the Chidori's half and blue chakra on the Rasengan's, both jutsus' sounds, and a bigger
 * blast at the end. A sparring dummy meets your jutsu with the other one, so this can be tried alone too.
 *
 * Final blow: a player killed by another player gets a K.O. title for everyone near, a shockwave, and their body sent
 * flying; the winner is held still a moment, like a fighting game's finishing freeze. Sparring dummies (Sparring) clash
 * back (mashing at their difficulty's speed) and get the K.O. too, so both can be tried alone.
 *
 * SRG names: m_9829_ send, m_8767_ sendParticles, m_6263_ playSound, m_6907_ players, m_20270_ distanceTo,
 * m_20154_ getLookAngle, m_146908_ getYRot, m_213877_ isRemoved, m_9232_ hasDisconnected, m_146870_ discard,
 * m_6469_ hurt, m_269291_ damageSources, m_269075_ playerAttack, m_183634_ resetFallDistance, m_20334_ setDeltaMovement,
 * f_19864_ hurtMarked, m_269333_ mobAttack, m_6021_ teleportTo, m_146922_ setYRot, m_5616_ setYHeadRot, m_130944_ withStyle(ChatFormatting...), m_6084_ isAlive.
 */
final class JutsuClash {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/jutsuclash");
    /** Struggle length, ticks. */
    private static final int STRUGGLE_TICKS = 50;
    /** The black Chidori vs Rasengan struggle (user: "the clash should last longer"). */
    private static final int BLACK_STRUGGLE_TICKS = 110;
    /** Distance from the middle each player is held at. */
    private static final double HOLD = 1.3D;
    /** Both with a jutsu out, this close and facing each other: clash. */
    private static final double MEET_RANGE = 3.0D;
    private static final double FACING = 0.6D;
    /** Winning by this many presses or fewer is a draw. */
    private static final int DRAW_MARGIN = 1;
    private static final float WIN_DAMAGE = 24.0F;
    private static final float DRAW_DAMAGE = 6.0F;
    private static final int BAR = 20;
    private static final String PUSH = "ninjatools:clash_push";
    private static final double DOME_START = 1.2D;
    private static final double DOME_END = 3.5D;
    private static final ParticleOptions RASENGAN_CHAKRA = new DustParticleOptions(new Vector3f(0.35F, 0.65F, 1.0F), 1.6F);

    private static final class Struggle {
        final ServerPlayer a;
        /** The other player, or a sparring dummy (no jutsu entity, mashes on its own). */
        final LivingEntity b;
        final Entity jutsuA;
        final Entity jutsuB;
        final int dummyMashEvery;
        final Vec3 mid;
        /** Horizontal unit vector from a to b. */
        final Vec3 dir;
        /** Chidori against Rasengan (or either against a dummy): the Valley of the End dome. */
        final boolean valley;
        /** a's jutsu is the Chidori (for which half of the dome is lightning). */
        final boolean aChidori;
        /** Rasengan vs black Chidori: the black sphere ending, a longer struggle, lost arms on a draw. */
        final boolean blackSphere;
        final int length;
        int ticks;
        int mashA;
        int mashB;
        long lastMashA = -1L;
        long lastMashB = -1L;

        Struggle(ServerPlayer a, LivingEntity b, Entity jutsuA, Entity jutsuB) {
            this.a = a;
            this.b = b;
            this.jutsuA = jutsuA;
            this.jutsuB = jutsuB;
            this.dummyMashEvery = Sparring.mashEvery(b);
            this.mid = a.m_20182_().m_82549_(b.m_20182_()).m_82490_(0.5D);
            this.dir = NinjaCombat.flatDir(a, b);
            this.aChidori = jutsuA instanceof EntityChidori.EC;
            boolean bChidori = jutsuB instanceof EntityChidori.EC;
            this.valley = jutsuB == null || aChidori != bChidori;
            this.blackSphere = valley && (black(jutsuA) || black(jutsuB));
            this.length = blackSphere ? BLACK_STRUGGLE_TICKS : STRUGGLE_TICKS;
        }

        boolean has(Entity e) {
            return e == a || e == b;
        }
    }

    private static final List<Struggle> STRUGGLES = new ArrayList<>();

    private JutsuClash() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, JutsuClash::onLivingAttack);
        MinecraftForge.EVENT_BUS.addListener(JutsuClash::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(JutsuClash::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(JutsuClash::onDeath);
    }

    /** The Rasengan or Chidori this player has out, if any. */
    static Entity heldJutsu(ServerPlayer player) {
        for (Entity e : player.m_9236_().m_45976_(Entity.class, player.m_20191_().m_82400_(4.0D))) {
            if (e.m_213877_()) {
                continue;
            }
            if (e instanceof EntityRasengan.EC r && r.getRasenganOwner() == player) {
                return e;
            }
            if (e instanceof EntityChidori.EC c && c.getOwner() == player) {
                return e;
            }
        }
        return null;
    }

    /** In a jutsu clash right now. */
    static boolean busy(Entity e) {
        return struggleOf(e) != null;
    }

    private static Struggle struggleOf(Entity e) {
        for (Struggle s : STRUGGLES) {
            if (s.has(e)) {
                return s;
            }
        }
        return null;
    }

    private static boolean facing(Entity from, Entity to, double min) {
        Vec3 look = from.m_20154_();
        Vec3 flat = new Vec3(look.f_82479_, 0.0D, look.f_82481_);
        return flat.m_165925_() > 1.0E-4D && flat.m_82541_().m_82526_(NinjaCombat.flatDir(from, to)) >= min;
    }

    /** A jutsu (or anything) about to hit a player who has their own jutsu out and faces the attacker: clash instead. */
    private static void onLivingAttack(LivingAttackEvent event) {
        if (!(event.getSource().m_7639_() instanceof LivingEntity attacker) || !NinjaCombat.enabled.get()
                || attacker == event.getEntity() || AirSlice.active(attacker)) {
            return;
        }
        // Your jutsu about to hit a sparring dummy: it meets it with its own.
        if (Sparring.clashesJutsu(event.getEntity()) && attacker instanceof ServerPlayer player && struggleOf(player) == null
                && struggleOf(event.getEntity()) == null) {
            Entity mine = heldJutsu(player);
            if (mine != null) {
                event.setCanceled(true);
                start(player, event.getEntity(), mine, null);
                return;
            }
        }
        Struggle s = struggleOf(event.getEntity());
        if (s != null) {
            if (s.has(attacker)) {
                event.setCanceled(true);
            }
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer victim) || !(attacker instanceof ServerPlayer)) {
            return;
        }
        if (struggleOf(attacker) != null || !facing(victim, attacker, 0.2D)) {
            return;
        }
        Entity jutsuA = heldJutsu((ServerPlayer) attacker);
        Entity jutsuV = jutsuA == null ? null : heldJutsu(victim);
        if (jutsuV != null) {
            event.setCanceled(true);
            start((ServerPlayer) attacker, victim, jutsuA, jutsuV);
        }
    }

    /** Two jutsus out, close and face to face: clash before either lands. */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER || !(event.player instanceof ServerPlayer player)
                || !NinjaCombat.enabled.get() || struggleOf(player) != null || AirSlice.active(player)) {
            return;
        }
        Entity mine = null;
        for (ServerPlayer other : player.m_9236_().m_45976_(ServerPlayer.class, player.m_20191_().m_82400_(MEET_RANGE))) {
            if (other == player || !other.m_6084_() || struggleOf(other) != null || player.m_20270_(other) > MEET_RANGE
                    || !facing(player, other, FACING) || !facing(other, player, FACING)) {
                continue;
            }
            if (mine == null) {
                mine = heldJutsu(player);
                if (mine == null) {
                    return;
                }
            }
            Entity theirs = heldJutsu(other);
            if (theirs != null) {
                start(player, other, mine, theirs);
                return;
            }
        }
        // Walking up to a sparring dummy with a jutsu out, facing it.
        for (LivingEntity dummy : player.m_9236_().m_45976_(LivingEntity.class, player.m_20191_().m_82400_(MEET_RANGE * 0.7D))) {
            if (!Sparring.clashesJutsu(dummy) || !dummy.m_6084_() || struggleOf(dummy) != null || !facing(player, dummy, FACING)) {
                continue;
            }
            if (mine == null) {
                mine = heldJutsu(player);
                if (mine == null) {
                    return;
                }
            }
            start(player, dummy, mine, null);
            return;
        }
    }

    private static void start(ServerPlayer a, LivingEntity b, Entity jutsuA, Entity jutsuB) {
        Struggle s = new Struggle(a, b, jutsuA, jutsuB);
        STRUGGLES.add(s);
        NinjaNet.stopDash(a);
        NinjaNet.struggle(a, s.length);
        if (b instanceof ServerPlayer pb) {
            NinjaNet.stopDash(pb);
            NinjaNet.struggle(pb, s.length);
        }
        ServerLevel level = (ServerLevel) a.m_9236_();
        Vec3 c = s.mid.m_82520_(0.0D, 1.2D, 0.0D);
        level.m_8767_(ParticleTypes.f_123747_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        play(level, c, SoundEvents.f_215771_, 1.2F, 1.2F);
        play(level, c, SoundEvents.f_11913_, 0.8F, 1.6F);
        NinjaCombat.shakeBoth(a, b, 1.5F);
        NinjaCombat.holdPose(a, PUSH);
        NinjaCombat.holdPose(b, PUSH);
        Component msg = Component.m_237113_(s.valley ? "CHIDORI VS RASENGAN! MASH M1!" : "JUTSU CLASH! MASH M1!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        a.m_5661_(msg, true);
        if (b instanceof ServerPlayer pb) {
            pb.m_5661_(msg, true);
        }
    }

    /** The client sends one of these per M1 during a struggle; at most one counts per tick. */
    static void onMash(ServerPlayer player) {
        if (UltraRasengan.onMash(player) || ShurikenClash.onMash(player) || SusanooClash.onMash(player)) {
            return;
        }
        Struggle s = struggleOf(player);
        if (s == null) {
            // Not ours: maybe a bomb clash.
            BombClash.onMash(player);
            return;
        }
        long now = player.m_9236_().m_46467_();
        if (player == s.a && now != s.lastMashA) {
            s.lastMashA = now;
            s.mashA++;
        } else if (player == s.b && now != s.lastMashB) {
            s.lastMashB = now;
            s.mashB++;
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!BURSTS.isEmpty()) {
            BURSTS.removeIf(x -> {
                if (x.level().m_46467_() < x.when()) {
                    return false;
                }
                burst(x);
                return true;
            });
        }
        if (STRUGGLES.isEmpty()) {
            return;
        }
        Iterator<Struggle> it = STRUGGLES.iterator();
        while (it.hasNext()) {
            Struggle s = it.next();
            if (!valid(s)) {
                it.remove();
                end(s);
                continue;
            }
            s.ticks++;
            if (s.dummyMashEvery > 0 && s.ticks % s.dummyMashEvery == 0) {
                s.mashB++;
            }
            if (s.ticks >= s.length) {
                it.remove();
                resolve(s);
                continue;
            }
            hold(s);
        }
    }

    private static boolean valid(Struggle s) {
        return s.a.m_6084_() && s.b.m_6084_() && !s.a.m_9232_() && !(s.b instanceof ServerPlayer pb && pb.m_9232_())
                && !s.b.m_213877_() && s.a.m_9236_() == s.b.m_9236_();
    }

    /** Keeps both in place facing each other; the meeting point slides toward whoever is losing. */
    private static void hold(Struggle s) {
        double lead = Math.max(-0.8D, Math.min(0.8D, (s.mashA - s.mashB) * 0.08D));
        Vec3 center = s.mid.m_82549_(s.dir.m_82490_(lead));
        Vec3 posA = center.m_82546_(s.dir.m_82490_(HOLD + lead));
        Vec3 posB = center.m_82549_(s.dir.m_82490_(HOLD - lead));
        float yawA = (float) Math.toDegrees(Math.atan2(-s.dir.f_82479_, s.dir.f_82481_));
        place(s.a, posA, yawA);
        place(s.b, posB, yawA + 180.0F);
        ServerLevel level = (ServerLevel) s.a.m_9236_();
        Vec3 c = center.m_82520_(0.0D, 1.2D, 0.0D);
        if (s.ticks % 2 == 0) {
            // The collision, drawn (RasenganChidoriClient): each side its own jutsu, the seam where they meet.
            fx(s, level, (float) lead);
        }
        level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 2, 0.25D, 0.25D, 0.25D, 0.4D);
        if (s.ticks % 4 == 0) {
            level.m_8767_(ParticleTypes.f_123796_, c.f_82479_, s.mid.f_82480_ + 0.1D, c.f_82481_, 6, 0.8D, 0.05D, 0.8D, 0.08D);
            play(level, c, SoundEvents.f_11739_, 0.5F, 1.4F + s.ticks * 0.01F);
            NinjaCombat.shakeBoth(s.a, s.b, 0.4F);
        }
        if (s.valley) {
            dome(s, level, c);
        }
        if (s.jutsuB == null) {
            // The dummy's "jutsu": a swirl in front of it.
            Vec3 h = posB.m_82546_(s.dir.m_82490_(0.6D)).m_82520_(0.0D, 1.2D, 0.0D);
            level.m_8767_(ParticleTypes.f_123810_, h.f_82479_, h.f_82480_, h.f_82481_, 4, 0.2D, 0.2D, 0.2D, 0.05D);
        }
        if (s.ticks % 2 == 0) {
            s.a.m_5661_(bar(s.mashA, s.mashB), true);
            if (s.b instanceof ServerPlayer pb) {
                pb.m_5661_(bar(s.mashB, s.mashA), true);
            }
        }
    }

    /**
     * The Valley of the End dome: a half sphere around the clash, growing as it goes on; each side's half shows its
     * jutsu (lightning for the Chidori, blue chakra for the Rasengan), and both jutsus' sounds take turns.
     */
    private static void dome(Struggle s, ServerLevel level, Vec3 c) {
        double radius = DOME_START + (DOME_END - DOME_START) * Math.min(1.0D, s.ticks / (double) s.length);
        java.util.Random rand = new java.util.Random(s.ticks * 31L + s.a.m_19879_());
        for (int i = 0; i < 6; i++) {
            double theta = rand.nextDouble() * Math.PI * 2.0D;
            double y = rand.nextDouble();
            double ring = Math.sqrt(1.0D - y * y);
            Vec3 off = new Vec3(Math.cos(theta) * ring, y, Math.sin(theta) * ring).m_82490_(radius);
            // Points on a's side of the middle show a's jutsu.
            boolean aSide = off.f_82479_ * s.dir.f_82479_ + off.f_82481_ * s.dir.f_82481_ < 0.0D;
            boolean chidori = aSide == s.aChidori;
            Vec3 p = c.m_82520_(off.f_82479_, off.f_82480_ - 1.0D, off.f_82481_);
            level.m_8767_(chidori ? ParticleTypes.f_175830_ : RASENGAN_CHAKRA, p.f_82479_, p.f_82480_, p.f_82481_, 1,
                    0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (s.ticks % 10 == 0) {
            level.m_8767_(ParticleTypes.f_123747_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        if (s.ticks % 8 == 0) {
            boolean chidoriTurn = s.ticks % 16 == 0;
            NinjaCombat.scSound(chidoriTurn == s.aChidori ? s.a : s.b, chidoriTurn ? "chidori" : "rasengan_during",
                    SoundEvents.f_11739_, 0.9F, 1.0F);
        }
    }

    /** Each side's jutsu for the drawing: the Chidori's, or the Rasengan's (a dummy meets you with the other one). */
    private static int type(Entity jutsu, boolean other) {
        return jutsu instanceof EntityChidori.EC ? RasenganChidoriClient.CHIDORI : jutsu == null && other ? RasenganChidoriClient.CHIDORI
                : RasenganChidoriClient.RASENGAN;
    }

    private static void fx(Struggle s, ServerLevel level, float lead) {
        int aType = type(s.jutsuA, false);
        int bType = s.jutsuB == null ? (aType == RasenganChidoriClient.CHIDORI ? RasenganChidoriClient.RASENGAN : RasenganChidoriClient.CHIDORI)
                : type(s.jutsuB, false);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(s.mid) < 128.0D) {
                NinjaNet.clashFx(o, s.a.m_19879_(), s.b.m_19879_(), aType, bType, s.length - s.ticks + 3, s.length, lead);
            }
        }
    }

    private static void place(LivingEntity e, Vec3 pos, float yaw) {
        e.m_20334_(0.0D, 0.0D, 0.0D);
        e.m_183634_();
        if (e instanceof ServerPlayer p) {
            p.f_8906_.m_9774_(pos.f_82479_, pos.f_82480_, pos.f_82481_, yaw, 0.0F);
        } else {
            e.m_6021_(pos.f_82479_, pos.f_82480_, pos.f_82481_);
            e.m_146922_(yaw);
            e.m_5616_(yaw);
        }
    }

    private static void stopPush(LivingEntity e) {
        try {
            if (CustomAnimations.isPlaying(e, PUSH)) {
                CustomAnimations.stopAnimation(e);
            }
        } catch (RuntimeException ex) {
            // ShinobiCraft's animation code changed.
        }
    }

    /** Tug-of-war bar: your side fills as you out-mash them. */
    static Component bar(int mine, int theirs) {
        int total = mine + theirs;
        int filled = total == 0 ? BAR / 2 : (int) Math.round((double) mine / total * BAR);
        return Component.m_237113_("YOU ").m_130940_(ChatFormatting.AQUA)
                .m_7220_(Component.m_237113_("|".repeat(filled)).m_130940_(ChatFormatting.AQUA))
                .m_7220_(Component.m_237113_("|".repeat(BAR - filled)).m_130940_(ChatFormatting.RED))
                .m_7220_(Component.m_237113_(" THEM  - MASH M1!").m_130940_(ChatFormatting.RED));
    }

    /** A Chidori with the black look (Curse Mark or Sasuke's Rinnegan: ChidoriAssist.BLACK_TAG). */
    private static boolean black(Entity jutsu) {
        return jutsu instanceof EntityChidori.EC && jutsu.m_7770_() != null && jutsu.m_7770_().getString().startsWith(ChidoriAssist.BLACK_TAG);
    }

    /** The black sphere's radius and how long it lasts (ClashClient.BLACK_SPHERE). */
    private static final float SPHERE_RADIUS = 16.0F;
    private static final int SPHERE_LIFE = 70;
    /** When it bursts (ClashClient bursts it over its last 12 ticks): a real blast and crater this big. */
    private static final int SPHERE_BURST_AT = SPHERE_LIFE - 12;
    private static final int SPHERE_CRATER = 14;
    /** A draw only takes the arm of someone at this share of their max health or less (after the draw's blast). */
    private static final float LOSE_ARM_HP = 0.2F;
    private static final float SPHERE_BLAST_DAMAGE = 40.0F;

    private record Burst(ServerLevel level, Vec3 at, LivingEntity by, LivingEntity a, LivingEntity b, long when) {
    }

    private static final List<Burst> BURSTS = new ArrayList<>();

    /** The sphere bursting: everyone near feels it, a crater, a blast for anyone caught (not the two in the clash). */
    private static void burst(Burst x) {
        ServerLevel level = x.level();
        Vec3 c = x.at();
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 200.0D) {
                NinjaNet.orb(o, c, SPHERE_RADIUS * 1.6F, 40, OrbClient.CLASH);
                NinjaNet.shake(o, o.m_20182_().m_82554_(c) < 40.0D ? 4.0F : 2.0F);
            }
        }
        play(level, c, SoundEvents.f_11913_, 4.0F, 0.5F);
        play(level, c, SoundEvents.f_12090_, 3.0F, 0.6F);
        level.m_255391_(x.by(), c.f_82479_, c.f_82480_, c.f_82481_, 6.0F, false, net.minecraft.world.level.Level.ExplosionInteraction.NONE);
        new net.narutomod.event.EventSphericalExplosion(Craters.on(level), x.by(), (int) c.f_82479_, (int) c.f_82480_ - 1, (int) c.f_82481_,
                SPHERE_CRATER, 0L, 0.0F);
        for (LivingEntity e : level.m_45976_(LivingEntity.class, new net.minecraft.world.phys.AABB(c, c).m_82400_(SPHERE_RADIUS * 1.3D))) {
            if (e == x.a() || e == x.b() || !e.m_6084_()) {
                continue;
            }
            double d = e.m_20182_().m_82554_(c);
            float dmg = (float) (SPHERE_BLAST_DAMAGE * Math.max(0.2D, 1.0D - d / (SPHERE_RADIUS * 1.3D)));
            e.m_6469_(net.narutomod.item.ItemJutsu.causeJutsuDamage(x.by(), x.by()), dmg);
            Vec3 away = e.m_20182_().m_82546_(c).m_82541_();
            e.m_20256_(new Vec3(away.f_82479_ * 2.0D, 0.9D, away.f_82481_ * 2.0D));
            e.f_19864_ = true;
        }
        LOG.info("black sphere burst at {} {} {}", (int) c.f_82479_, (int) c.f_82480_, (int) c.f_82481_);
    }

    private static void resolve(Struggle s) {
        // Rasengan vs black Chidori: the original Valley of the End's black sphere instead of the usual blast.
        boolean sphere = s.blackSphere;
        end(s);
        ServerLevel level = (ServerLevel) s.a.m_9236_();
        Vec3 c = s.a.m_20182_().m_82549_(s.b.m_20182_()).m_82490_(0.5D).m_82520_(0.0D, 1.2D, 0.0D);
        if (!sphere) {
            level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 60, 0.5D, 0.5D, 0.5D, 0.9D);
            level.m_8767_(ParticleTypes.f_123796_, c.f_82479_, c.f_82480_ - 1.0D, c.f_82481_, 50, 2.0D, 0.1D, 2.0D, 0.2D);
        }
        play(level, c, SoundEvents.f_11913_, 1.5F, 0.7F);
        play(level, c, SoundEvents.f_12090_, 0.8F, 1.3F);
        NinjaCombat.shakeBoth(s.a, s.b, 2.5F);
        // The ending, drawn: a blast dome, and lightning bursting out if a Chidori was in it.
        if (sphere) {
            NinjaNet.clashFx(level, ClashClient.BLACK_SPHERE, c, s.dir, SPHERE_LIFE, NinjaCombat.clashGround(level, c), SPHERE_RADIUS);
            play(level, c, SoundEvents.f_12090_, 2.0F, 0.5F);
            BURSTS.add(new Burst(level, c, s.a, s.a, s.b, level.m_46467_() + SPHERE_BURST_AT));
        } else {
            for (ServerPlayer o : level.m_6907_()) {
                if (o.m_20182_().m_82554_(c) < 200.0D) {
                    NinjaNet.orb(o, c, s.valley ? 6.0F : 4.5F, 20, OrbClient.CLASH);
                }
            }
        }
        if (!sphere && (s.jutsuA instanceof EntityChidori.EC || s.jutsuB instanceof EntityChidori.EC || s.valley)) {
            java.util.Random rnd = new java.util.Random();
            for (int k = 0; k < 9; k++) {
                Vec3 d = new Vec3(rnd.nextGaussian(), rnd.nextGaussian() * 0.6D + 0.2D, rnd.nextGaussian()).m_82541_().m_82490_(3.0D + rnd.nextDouble() * 4.0D);
                ChidoriAssist.bolt(level, c, c.m_82549_(d), false, 8);
            }
        }
        if (s.valley && !sphere) {
            // The dome bursts.
            for (int i = 0; i < 6; i++) {
                level.m_8767_(ParticleTypes.f_123812_, c.f_82479_ + (i % 3 - 1) * 1.5D, c.f_82480_, c.f_82481_ + (i / 3 * 2 - 1) * 1.5D,
                        1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
            level.m_8767_(RASENGAN_CHAKRA, c.f_82479_, c.f_82480_, c.f_82481_, 120, 2.5D, 1.5D, 2.5D, 0.0D);
            level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 120, 2.5D, 1.5D, 2.5D, 1.0D);
            play(level, c, SoundEvents.f_12090_, 1.5F, 0.6F);
        }
        int diff = s.mashA - s.mashB;
        if (Math.abs(diff) <= DRAW_MARGIN) {
            blast(s.b, s.a, s.dir, DRAW_DAMAGE, 1.4D);
            blast(s.a, s.b, s.dir.m_82490_(-1.0D), DRAW_DAMAGE, 1.4D);
            if (sphere) {
                // A draw in the black sphere: the arm that held the jutsu is lost (the user's idea), but only for
                // someone already at LOSE_ARM_HP of their health or less, so it's a last-fight thing, not an opener.
                for (LivingEntity e : new LivingEntity[] {s.a, s.b}) {
                    if (e instanceof ServerPlayer p && p.m_21223_() <= p.m_21233_() * LOSE_ARM_HP) {
                        LostArm.take(p);
                    }
                }
            }
            Component msg = Component.m_237113_("DRAW!").m_130944_(ChatFormatting.YELLOW, ChatFormatting.BOLD);
            s.a.m_5661_(msg, true);
            if (s.b instanceof ServerPlayer pb) {
                pb.m_5661_(msg, true);
            }
            return;
        }
        LivingEntity winner = diff > 0 ? s.a : s.b;
        LivingEntity loser = diff > 0 ? s.b : s.a;
        Vec3 away = diff > 0 ? s.dir : s.dir.m_82490_(-1.0D);
        blast(loser, winner, away, WIN_DAMAGE, 2.6D);
        for (ServerPlayer o : level.m_6907_()) {
            if (o.m_20182_().m_82554_(c) < 160.0D) {
                NinjaNet.rasenganTrail(o, loser.m_19879_(), 20);
            }
        }
        if (winner instanceof ServerPlayer pw) {
            pw.m_5661_(Component.m_237113_("YOU WIN THE CLASH!").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        if (loser instanceof ServerPlayer pl) {
            pl.m_5661_(Component.m_237113_("Overpowered...").m_130940_(ChatFormatting.RED), true);
        }
    }

    private static void blast(LivingEntity target, LivingEntity by, Vec3 away, float damage, double power) {
        target.m_6469_(by instanceof ServerPlayer p ? p.m_269291_().m_269075_(p) : by.m_269291_().m_269333_(by), damage);
        NinjaCombat.freeze(target, 3, new Vec3(away.f_82479_ * power, 0.35D + power * 0.25D, away.f_82481_ * power));
        if (by instanceof ServerPlayer p) {
            NinjaCombat.trackLaunch(p, target);
        }
    }

    /** Struggle over: free the clients' M1 and spend both jutsus. */
    private static void end(Struggle s) {
        stopPush(s.a);
        stopPush(s.b);
        NinjaNet.struggle(s.a, 0);
        if (s.b instanceof ServerPlayer pb) {
            NinjaNet.struggle(pb, 0);
        }
        if (!s.jutsuA.m_213877_()) {
            s.jutsuA.m_146870_();
        }
        if (s.jutsuB != null && !s.jutsuB.m_213877_()) {
            s.jutsuB.m_146870_();
        }
    }

    // ---- final blow ----------------------------------------------------------------------------

    private static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof ServerPlayer || Sparring.isDummy(victim)) || !(event.getSource().m_7639_() instanceof ServerPlayer killer)
                || killer == victim || !NinjaCombat.enabled.get() || victim.m_9236_().m_5776_()) {
            return;
        }
        ServerLevel level = (ServerLevel) victim.m_9236_();
        Vec3 c = victim.m_20182_().m_82520_(0.0D, 1.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123812_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123747_, c.f_82479_, c.f_82480_, c.f_82481_, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.m_8767_(ParticleTypes.f_123796_, c.f_82479_, victim.m_20186_() + 0.1D, c.f_82481_, 60, 2.5D, 0.1D, 2.5D, 0.25D);
        level.m_8767_(ParticleTypes.f_175830_, c.f_82479_, c.f_82480_, c.f_82481_, 40, 0.5D, 0.6D, 0.5D, 0.8D);
        play(level, c, SoundEvents.f_12090_, 1.2F, 0.8F);
        play(level, c, SoundEvents.f_11913_, 1.2F, 0.6F);
        // The winner's finishing freeze; the body flies.
        NinjaCombat.freeze(killer, 10, null);
        Vec3 away = NinjaCombat.flatDir(killer, victim);
        victim.m_20334_(away.f_82479_ * 1.8D, 0.7D, away.f_82481_ * 1.8D);
        victim.f_19864_ = true;
        Component title = Component.m_237113_("K.O.").m_130944_(ChatFormatting.GOLD, ChatFormatting.BOLD);
        for (ServerPlayer p : level.m_6907_()) {
            if (p == killer || p == victim || p.m_20270_(victim) < 64.0F) {
                p.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(2, 30, 10));
                p.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
                NinjaNet.shake(p, p == killer || p == victim ? 3.0F : 1.0F);
            }
        }
    }

    private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.m_6263_(null, at.f_82479_, at.f_82480_, at.f_82481_, sound, SoundSource.PLAYERS, volume, pitch);
    }
}
