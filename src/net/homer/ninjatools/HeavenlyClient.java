package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Draws the reworked Heavenly Drill (HeavenlyFx) from what the server says (NinjaNet.HdFx): comets (the target
 * flying as a fireball, laying a burning streak on the ground under it), Naruto's rush trail, the red streak down,
 * and the dome. The cloud-layer effects need no message: whenever a comet crosses this dimension's cloud height
 * going up it punches through (cloudPunch), going down it leaves the spiral (cloudSpiral).
 * Logged as "[ninjatools/heavenlydrill-client]".
 *
 * SRG names: m_104583_ ClientLevel.effects, m_108871_ DimensionSpecialEffects.getCloudHeight, m_45547_ clip,
 * m_6815_ getEntity, m_20318_ getPosition(partial), f_19790_/f_19791_/f_19792_ xo/yo/zo.
 */
final class HeavenlyClient {
    static final int COMET_ON = 0, COMET_OFF = 1, TRAIL_ON = 2, TRAIL_OFF = 3, BEAM_ON = 6, BEAM_OFF = 7, DOME = 8, MOVE = 9, STOP = 10;
    /** Your own flight between the blows: the server sends where to and how fast each tick; the client flies you
     *  (server-pushed motion is capped at 3.9 blocks a tick and came out far slower in game). */
    private static Vec3 moveTo;
    private static float moveSpeed;
    private static double moveLast = -1000;
    private static final Logger LOG = LogManager.getLogger("ninjatools/heavenlydrill-client");
    private static final ShurikenFx.Mesh MESH = new ShurikenFx.Mesh();

    private static final class Comet {
        final int id;
        final long seed;
        Vec3 dir = new Vec3(0, 0, 1);
        Vec3 lastPos;
        boolean on = true;
        final List<double[]> burn = new ArrayList<>();   // x y z laidAt
        Comet(int id) { this.id = id; seed = id * 31L; }
    }
    private record Spot(Vec3 at, double start, float size) {}
    private static final class Beam {
        final int target;
        final Vec3 top;
        final double start;
        Vec3 last;
        Beam(int target, Vec3 top, double start) { this.target = target; this.top = top; this.start = start; }
    }

    private static final Map<Integer, Comet> COMETS = new HashMap<>();
    private static final Map<Integer, Double> TRAILS = new HashMap<>();
    private static final List<Spot> PUNCHES = new ArrayList<>();
    private static final List<Spot> SPIRALS = new ArrayList<>();
    private static final List<Spot> DOMES = new ArrayList<>();
    private static final Map<Integer, Beam> BEAMS = new HashMap<>();

    private HeavenlyClient() {}

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(HeavenlyClient::tick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, HeavenlyClient::render);
    }

    static void message(int kind, int id, double x, double y, double z, float size) {
        Minecraft mc = Minecraft.m_91087_();
        if (mc.f_91073_ == null) return;
        double now = mc.f_91073_.m_46467_();
        switch (kind) {
            case COMET_ON -> COMETS.computeIfAbsent(id, Comet::new).on = true;
            case COMET_OFF -> { Comet c = COMETS.get(id); if (c != null) c.on = false; }
            case TRAIL_ON -> TRAILS.put(id, now);
            case TRAIL_OFF -> TRAILS.remove(id);
            case BEAM_ON -> BEAMS.put(id, new Beam(id, new Vec3(x, y, z), now));
            case BEAM_OFF -> BEAMS.remove(id);
            case DOME -> { DOMES.add(new Spot(new Vec3(x, y, z), now, size)); BEAMS.clear(); }
            case MOVE -> { moveTo = new Vec3(x, y, z); moveSpeed = size; moveLast = now; return; }
            case STOP -> { moveTo = null; if (mc.f_91074_ != null) mc.f_91074_.m_20256_(Vec3.f_82478_); }
            default -> { }
        }
        LOG.info("fx kind={} id={} at {} {} {} size={}", kind, id, (int) x, (int) y, (int) z, size);
    }

    private static float cloudY(ClientLevel level) {
        try {
            return level.m_104583_().m_108871_();
        } catch (RuntimeException e) {
            return Float.NaN;
        }
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.m_91087_();
        ClientLevel level = mc.f_91073_;
        if (level == null) {
            COMETS.clear(); TRAILS.clear(); PUNCHES.clear(); SPIRALS.clear(); DOMES.clear(); BEAMS.clear();
            return;
        }
        double now = level.m_46467_();
        float cloud = cloudY(level);
        if (moveTo != null && mc.f_91074_ != null) {
            if (now - moveLast > 4 || now < moveLast - 40) {
                moveTo = null;
            } else {
                Vec3 v = moveTo.m_82546_(mc.f_91074_.m_20182_());
                double dist = v.m_82553_();
                if (dist > moveSpeed) v = dist < 1.0E-6 ? Vec3.f_82478_ : v.m_82490_(moveSpeed / dist);
                mc.f_91074_.m_20256_(v);
                mc.f_91074_.m_183634_();
            }
        }
        for (Iterator<Comet> it = COMETS.values().iterator(); it.hasNext(); ) {
            Comet c = it.next();
            c.burn.removeIf(b -> now - b[3] > HeavenlyFx.BURN_LIFE || now < b[3] - 40);
            Entity e = level.m_6815_(c.id);
            if (!c.on || e == null) {
                if (c.burn.isEmpty()) it.remove();
                continue;
            }
            Vec3 pos = e.m_20182_();
            if (c.lastPos != null) {
                Vec3 d = pos.m_82546_(c.lastPos);
                if (d.m_82556_() > 0.04D) c.dir = d.m_82541_();
                // Crossing the cloud layer.
                if (!Float.isNaN(cloud)) {
                    double mid = e.m_20206_() * 0.5D;
                    if (c.lastPos.f_82480_ + mid < cloud && pos.f_82480_ + mid >= cloud) {
                        PUNCHES.add(new Spot(new Vec3(pos.f_82479_, cloud, pos.f_82481_), now, 0));
                        LOG.info("cloud punch at y {}", cloud);
                    } else if (c.lastPos.f_82480_ + mid > cloud && pos.f_82480_ + mid <= cloud) {
                        SPIRALS.add(new Spot(new Vec3(pos.f_82479_, cloud, pos.f_82481_), now, 30.0F));
                        LOG.info("cloud spiral at y {}", cloud);
                    }
                }
            }
            c.lastPos = pos;
            // The burning streak: only while it's skimming low over real ground.
            if (Math.abs(c.dir.f_82480_) < 0.6D) {
                BlockHitResult hit = level.m_45547_(new ClipContext(pos.m_82520_(0, 0.3D, 0), pos.m_82520_(0, -6.0D, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, e));
                if (hit.m_6662_() != HitResult.Type.MISS) {
                    Vec3 g = hit.m_82450_();
                    double[] lastB = c.burn.isEmpty() ? null : c.burn.get(c.burn.size() - 1);
                    if (lastB == null || Math.hypot(g.f_82479_ - lastB[0], g.f_82481_ - lastB[2]) > 1.0D) {
                        c.burn.add(new double[] {g.f_82479_, g.f_82480_, g.f_82481_, now});
                    }
                }
            }
        }
        PUNCHES.removeIf(s -> now - s.start() > HeavenlyFx.PUNCH_LIFE);
        SPIRALS.removeIf(s -> now - s.start() > HeavenlyFx.SPIRAL_LIFE);
        DOMES.removeIf(s -> now - s.start() > HeavenlyFx.DOME_LIFE);
        BEAMS.values().removeIf(b -> now - b.start > 120);
    }

    private static boolean idle() {
        return COMETS.isEmpty() && TRAILS.isEmpty() && PUNCHES.isEmpty() && SPIRALS.isEmpty() && DOMES.isEmpty() && BEAMS.isEmpty();
    }

    private static float[] fx(Vec3 p, Vec3 cam) {
        return new float[] {(float) (p.f_82479_ - cam.f_82479_), (float) (p.f_82480_ - cam.f_82480_), (float) (p.f_82481_ - cam.f_82481_)};
    }

    private static float[] f(Vec3 v) {
        return new float[] {(float) v.f_82479_, (float) v.f_82480_, (float) v.f_82481_};
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || idle()) return;
        Minecraft mc = Minecraft.m_91087_();
        ClientLevel level = mc.f_91073_;
        if (level == null) return;
        float pt = event.getPartialTick();
        double now = level.m_46467_() + pt;
        Vec3 cam = event.getCamera().m_90583_();
        MESH.clear();
        for (Comet c : COMETS.values()) {
            int n = Math.min(c.burn.size(), 256);
            if (n > 1) {
                float[][] pts = new float[n][];
                float[] ages = new float[n];
                int from = c.burn.size() - n;
                for (int i = 0; i < n; i++) {
                    double[] b = c.burn.get(from + i);
                    pts[i] = fx(new Vec3(b[0], b[1], b[2]), cam);
                    ages[i] = (float) (now - b[3]);
                }
                HeavenlyFx.groundBurn(MESH, pts, ages, n, now);
            }
            Entity e = level.m_6815_(c.id);
            if (c.on && e != null) {
                Vec3 mid = e.m_20318_(pt).m_82520_(0, e.m_20206_() * 0.55D, 0);
                HeavenlyFx.comet(MESH, fx(mid, cam), f(c.dir), 0.9F, 9.0F, now, c.seed);
            }
        }
        for (Map.Entry<Integer, Double> t : TRAILS.entrySet()) {
            Entity e = level.m_6815_(t.getKey());
            if (e == null) continue;
            Vec3 v = new Vec3(e.m_20185_() - e.f_19790_, e.m_20186_() - e.f_19791_, e.m_20189_() - e.f_19792_);
            double speed = v.m_82553_();
            if (speed < 0.4D) continue;
            Vec3 mid = e.m_20318_(pt).m_82520_(0, e.m_20206_() * 0.5D, 0);
            HeavenlyFx.trail(MESH, fx(mid, cam), f(v.m_82541_()), (float) Math.min(8.0D, 2.0D + speed * 1.5D), 1.0F);
        }
        for (Spot s : PUNCHES) HeavenlyFx.cloudPunch(MESH, fx(s.at(), cam), (float) (now - s.start()));
        for (Spot s : SPIRALS) HeavenlyFx.cloudSpiral(MESH, fx(s.at(), cam), s.size(), (float) (now - s.start()));
        for (Beam b : BEAMS.values()) {
            Entity e = level.m_6815_(b.target);
            if (e != null) b.last = e.m_20318_(pt).m_82520_(0, e.m_20206_() * 0.5D, 0);
            if (b.last != null) HeavenlyFx.beam(MESH, fx(b.top, cam), fx(b.last, cam), (float) (now - b.start));
        }
        for (Spot s : DOMES) HeavenlyFx.dome(MESH, fx(s.at(), cam), s.size(), (float) (now - s.start()));
        Matrix4f m = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();
        flush(buffers, m, ShurikenFx.SOFT, FxTypes.SOFT);
        flush(buffers, m, ShurikenFx.GLOW, FxTypes.GLOW);
    }

    private static void flush(MultiBufferSource.BufferSource buffers, Matrix4f m, int pass, RenderType type) {
        int quads = MESH.quads[pass];
        if (quads == 0) return;
        VertexConsumer out = buffers.m_6299_(type);
        float[] d = MESH.data[pass];
        for (int i = 0, n = quads * 4; i < n; i++) {
            int at = i * 7;
            out.m_252986_(m, d[at], d[at + 1], d[at + 2]).m_85950_(d[at + 3], d[at + 4], d[at + 5], d[at + 6]).m_5752_();
        }
        buffers.m_109912_(type);
    }
}
