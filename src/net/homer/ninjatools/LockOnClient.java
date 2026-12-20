package net.homer.ninjatools;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 3D combat Target Lock-On (client-only). Press the Lock-On key to lock onto the enemy closest to your crosshair,
 * press again to unlock. Smoothly turns your camera and player facing every render frame (frame-rate independent, no
 * 20 TPS jitter) so circling, Ninja Step orbiting, guarding, Chakra Dash, air juggles and jutsu aim stay glued to your
 * opponent. Auto-unlocks on death, world change, invisibility, range (>36 blocks) or 2 s out of line of sight.
 * Draws a crisp minimal diamond reticle on the target's chest and a compact top-center HP/name pill.
 * Logged as "[ninjatools/lockon]".
 *
 * SRG names: m_91087_ getInstance, f_91074_ player, f_91073_ level, f_91080_ screen, m_91104_ isPaused, f_91066_ options,
 * m_92176_ getCameraType, m_90859_ consumeClick, m_6815_ getEntity, m_19879_ getId, m_6084_ isAlive, m_213877_ isRemoved,
 * m_5833_ isSpectator, m_20177_ isInvisibleTo, m_7307_ isAlliedTo, m_142582_ hasLineOfSight, m_20270_ distanceTo,
 * m_20299_ getEyePosition(partial), m_20318_ getPosition(partial), m_20154_ getLookAngle, m_20191_ getBoundingBox,
 * m_82400_ inflate, m_45976_ getEntitiesOfClass, m_20205_ getBbWidth, m_20206_ getBbHeight, m_146908_ getYRot,
 * m_146909_ getXRot, m_146922_ setYRot, m_146926_ setXRot, f_19859_ yRotO, f_19860_ xRotO, m_5616_ setYHeadRot,
 * f_20886_ yHeadRotO, m_5496_ playSound, f_12088_ LEVER_CLICK, m_7755_ getName, m_21223_ getHealth, m_21233_ getMaxHealth,
 * m_91268_ getWindow, m_85445_ getGuiScaledWidth, f_91062_ font, m_280509_ fill, m_280056_ drawString, m_92895_ width,
 * m_90583_ Camera.getPosition, m_85850_ last, m_252922_ pose, m_91269_ renderBuffers, m_110104_ bufferSource,
 * m_6299_ getBuffer, m_109912_ endBatch, m_14177_ Mth.wrapDegrees, m_14036_ Mth.clamp.
 */
final class LockOnClient {
    private static final Logger LOG = LogManager.getLogger("ninjatools/lockon");

    static final double ACQUIRE_RANGE = 28.0D;
    static final double BREAK_RANGE = 36.0D;
    private static final int LOS_GRACE = 40;
    private static final float TRACK_RATE = 18.0F;
    private static final float PITCH_LIMIT = 75.0F;

    private static int targetId = -1;
    private static Object lastLevel;
    private static int losLostTicks;
    private static int lockAge;
    private static long lastFrameNs;

    private LockOnClient() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, TickEvent.RenderTickEvent.class,
                LockOnClient::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class,
                LockOnClient::onRenderLevel);
    }

    static boolean active() {
        return targetId >= 0;
    }

    /** Current valid locked target (within BREAK_RANGE), or null. */
    static LivingEntity target(Minecraft mc) {
        if (targetId < 0 || mc == null) {
            return null;
        }
        LocalPlayer p = mc.f_91074_;
        ClientLevel lvl = mc.f_91073_;
        if (p == null || lvl == null) {
            return null;
        }
        Entity e = lvl.m_6815_(targetId);
        if (e instanceof LivingEntity le && valid(p, le, BREAK_RANGE)) {
            return le;
        }
        return null;
    }

    /** Locked target if it is valid and within maxRange (used by Dash, Flicker, Blink, Jutsu Rush). */
    static LivingEntity targetWithin(LocalPlayer p, double maxRange) {
        if (targetId < 0 || p == null) {
            return null;
        }
        Minecraft mc = Minecraft.m_91087_();
        LivingEntity t = target(mc);
        if (t != null && p.m_20270_(t) <= maxRange) {
            return t;
        }
        return null;
    }

    static void clear() {
        targetId = -1;
        losLostTicks = 0;
        lockAge = 0;
        lastFrameNs = 0L;
    }

    static void tick(Minecraft mc, KeyMapping key) {
        LocalPlayer p = mc.f_91074_;
        ClientLevel lvl = mc.f_91073_;
        if (p == null || lvl == null || lvl != lastLevel || !p.m_6084_() || p.m_5833_()) {
            lastLevel = lvl;
            if (targetId >= 0) {
                clear();
            }
            while (key.m_90859_()) {
            }
            return;
        }

        while (key.m_90859_()) {
            if (mc.f_91080_ != null || !NinjaCombat.enabled.get()) {
                continue;
            }
            if (targetId >= 0) {
                LOG.info("unlock (manual)");
                clear();
                p.m_5496_(SoundEvents.f_12088_, 0.35F, 1.15F);
            } else {
                LivingEntity found = pickTarget(p);
                if (found != null) {
                    targetId = found.m_19879_();
                    losLostTicks = 0;
                    lockAge = 0;
                    lastFrameNs = 0L;
                    p.m_5496_(SoundEvents.f_12088_, 0.4F, 1.85F);
                    LOG.info("lock target={} id={} dist={}", found.m_7755_().getString(), targetId,
                            String.format("%.1f", p.m_20270_(found)));
                } else {
                    p.m_5496_(SoundEvents.f_12088_, 0.25F, 0.75F);
                }
            }
        }

        if (targetId < 0) {
            return;
        }
        if (!NinjaCombat.enabled.get()) {
            clear();
            return;
        }
        LivingEntity t = target(mc);
        if (t == null) {
            LOG.info("unlock (target gone or out of range)");
            clear();
            return;
        }
        lockAge++;
        if (p.m_142582_(t)) {
            losLostTicks = 0;
        } else {
            losLostTicks++;
            if (losLostTicks > LOS_GRACE) {
                LOG.info("unlock (line of sight lost)");
                clear();
            }
        }
    }

    private static boolean valid(LocalPlayer p, LivingEntity e, double maxDist) {
        if (e == null || e == p || !e.m_6084_() || e.m_213877_() || e.m_5833_()) {
            return false;
        }
        if (e instanceof HolderBat || e instanceof AnimatedClone || e instanceof ArmorStand) {
            return false;
        }
        if (e.m_20177_(p) || e.m_7307_(p)) {
            return false;
        }
        return p.m_20270_(e) <= maxDist;
    }

    private static LivingEntity pickTarget(LocalPlayer p) {
        Vec3 eye = p.m_20299_(1.0F);
        Vec3 look = p.m_20154_();
        LivingEntity best = null;
        double bestScore = -Double.MAX_VALUE;
        for (LivingEntity e : p.m_9236_().m_45976_(LivingEntity.class, p.m_20191_().m_82400_(ACQUIRE_RANGE))) {
            if (!valid(p, e, ACQUIRE_RANGE) || !p.m_142582_(e)) {
                continue;
            }
            Vec3 chest = e.m_20318_(1.0F).m_82520_(0.0D, e.m_20206_() * 0.58D, 0.0D);
            Vec3 to = chest.m_82546_(eye);
            double dist = to.m_82553_();
            if (dist < 1.0E-3D || dist > ACQUIRE_RANGE) {
                continue;
            }
            double dot = to.m_82490_(1.0D / dist).m_82526_(look);
            if (dot < 0.45D) {
                continue;
            }
            double priority = (e instanceof Player || e instanceof Monster || e.getClass().getName().startsWith("net.narutomod."))
                    ? 0.08D : 0.0D;
            double score = dot - (dist / ACQUIRE_RANGE) * 0.22D + priority;
            if (score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- smooth frame-rate camera tracking

    /** Runs every render frame before Camera.setup so both 1st and 3rd person cameras track with zero 1-frame lag. */
    private static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || targetId < 0) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer p = mc.f_91074_;
        if (p == null || mc.f_91080_ != null || mc.m_91104_() || ModesWheel.isOpen() || DimensionWheel.isOpen()) {
            lastFrameNs = 0L;
            return;
        }
        LivingEntity t = target(mc);
        if (t == null) {
            lastFrameNs = 0L;
            return;
        }
        float partial = event.renderTickTime;
        Vec3 eye = p.m_20299_(partial);
        Vec3 chest = t.m_20318_(partial).m_82520_(0.0D, t.m_20206_() * 0.58D, 0.0D);
        double dx = chest.f_82479_ - eye.f_82479_;
        double dy = chest.f_82480_ - eye.f_82480_;
        double dz = chest.f_82481_ - eye.f_82481_;
        double horiz = Math.hypot(dx, dz);

        float curYaw = p.m_146908_();
        float curPitch = p.m_146909_();
        float wantYaw = horiz > 0.15D ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : curYaw;
        float wantPitch = Mth.m_14036_((float) Math.toDegrees(-Math.atan2(dy, Math.max(0.001D, horiz))), -PITCH_LIMIT, PITCH_LIMIT);

        long nowNs = System.nanoTime();
        float dt = lastFrameNs == 0L ? 0.016F : Math.max(0.0001F, Math.min(0.05F, (nowNs - lastFrameNs) * 1.0E-9F));
        lastFrameNs = nowNs;

        float k = 1.0F - (float) Math.exp(-TRACK_RATE * dt);
        float newYaw = curYaw + Mth.m_14177_(wantYaw - curYaw) * k;
        float newPitch = Mth.m_14036_(curPitch + (wantPitch - curPitch) * k, -85.0F, 85.0F);

        p.m_146922_(newYaw);
        p.f_19859_ = newYaw;
        p.m_146926_(newPitch);
        p.f_19860_ = newPitch;
        p.m_5616_(newYaw);
        p.f_20886_ = newYaw;
    }

    // ---------------------------------------------------------------- minimal 3D reticle

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (targetId < 0 || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        LivingEntity t = target(mc);
        if (t == null) {
            return;
        }
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().m_90583_();
        Vec3 worldChest = t.m_20318_(partial).m_82520_(0.0D, t.m_20206_() * 0.58D, 0.0D);
        Vector3f c = ElementPackClient.rel(worldChest, cam);
        float dist = c.length();
        if (dist < 0.25F) {
            return;
        }
        // Pull reticle cleanly in front of the target's torso so it never clips inside their model.
        Vector3f toCam = new Vector3f(c).negate().normalize();
        float pull = Math.min(dist * 0.45F, t.m_20205_() * 0.55F + 0.18F);
        c.add(new Vector3f(toCam).mul(pull));

        Vector3f right = new Vector3f(toCam).cross(0.0F, 1.0F, 0.0F);
        if (right.lengthSquared() < 1.0E-4F) {
            right.set(1.0F, 0.0F, 0.0F);
        }
        right.normalize();
        Vector3f up = new Vector3f(right).cross(toCam).normalize();

        float elapsed = lockAge + partial;
        float snap = elapsed < 5.0F ? 1.0F + 0.65F * (1.0F - ElementPackClient.easeOut(elapsed / 5.0F)) : 1.0F;
        float r = Math.min(0.75F, (0.24F + dist * 0.014F)) * snap;
        float arm = r * 0.42F;
        float wCore = Math.min(0.055F, 0.018F + dist * 0.0014F);
        float wGlow = wCore * 2.4F;
        float spin = elapsed * 0.045F;

        Matrix4f mat = event.getPoseStack().m_85850_().m_252922_();
        MultiBufferSource.BufferSource buffers = mc.m_91269_().m_110104_();

        VertexConsumer soft = buffers.m_6299_(FxTypes.SOFT);
        drawBrackets(soft, mat, c, right, up, r, arm, wCore, spin, 0.96F, 0.99F, 1.0F, 0.92F);
        drawCenterPip(soft, mat, c, right, up, wCore * 1.4F, 0.98F, 1.0F, 1.0F, 0.92F);
        buffers.m_109912_(FxTypes.SOFT);

        VertexConsumer glow = buffers.m_6299_(FxTypes.GLOW);
        drawBrackets(glow, mat, c, right, up, r, arm, wGlow, spin, 0.35F, 0.88F, 1.0F, 0.38F);
        drawCenterPip(glow, mat, c, right, up, wGlow * 1.3F, 0.45F, 0.92F, 1.0F, 0.42F);
        buffers.m_109912_(FxTypes.GLOW);
    }

    private static Vector3f pt(Vector3f c, Vector3f right, Vector3f up, float x, float y) {
        return new Vector3f(c).add(right.x * x + up.x * y, right.y * x + up.y * y, right.z * x + up.z * y);
    }

    /** Four crisp diamond-rotated L-brackets framing the target's chest. */
    private static void drawBrackets(VertexConsumer out, Matrix4f mat, Vector3f c, Vector3f right, Vector3f up,
                                     float r, float arm, float w, float spin,
                                     float red, float green, float blue, float alpha) {
        for (int i = 0; i < 4; i++) {
            float a = spin + i * 1.5707963F;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            // Tangent directions pointing back along the two diamond edges from this corner.
            float tx = -sa, ty = ca;
            float ex1 = (-ca + tx) * 0.70710678F, ey1 = (-sa + ty) * 0.70710678F;
            float ex2 = (-ca - tx) * 0.70710678F, ey2 = (-sa - ty) * 0.70710678F;
            Vector3f corner = pt(c, right, up, ca * r, sa * r);
            Vector3f p1 = pt(c, right, up, ca * r + ex1 * arm, sa * r + ey1 * arm);
            Vector3f p2 = pt(c, right, up, ca * r + ex2 * arm, sa * r + ey2 * arm);
            ElementPackClient.ribbon(out, mat, corner, p1, w, red, green, blue, alpha);
            ElementPackClient.ribbon(out, mat, corner, p2, w, red, green, blue, alpha);
        }
    }

    private static void drawCenterPip(VertexConsumer out, Matrix4f mat, Vector3f c, Vector3f right, Vector3f up,
                                      float s, float red, float green, float blue, float alpha) {
        Vector3f p0 = pt(c, right, up, 0.0F, s);
        Vector3f p1 = pt(c, right, up, s, 0.0F);
        Vector3f p2 = pt(c, right, up, 0.0F, -s);
        Vector3f p3 = pt(c, right, up, -s, 0.0F);
        Vector3f[] q = {p0, p1, p2, p3};
        for (int i = 0; i < 4; i++) {
            out.m_252986_(mat, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
        for (int i = 3; i >= 0; i--) {
            out.m_252986_(mat, q[i].x, q[i].y, q[i].z).m_85950_(red, green, blue, alpha).m_5752_();
        }
    }

    // ---------------------------------------------------------------- compact target HUD pill

    static void drawHud(GuiGraphics g, Minecraft mc) {
        if (targetId < 0 || mc.f_91080_ != null) {
            return;
        }
        LocalPlayer p = mc.f_91074_;
        LivingEntity t = target(mc);
        if (p == null || t == null) {
            return;
        }
        int sw = mc.m_91268_().m_85445_();
        int boxW = 144;
        int x0 = (sw - boxW) / 2;
        int y0 = 10;

        String name = t.m_7755_().getString();
        if (name.length() > 18) {
            name = name.substring(0, 17) + "...";
        }
        String distText = Math.round(p.m_20270_(t)) + "m";
        float hp = Math.max(0.0F, t.m_21223_());
        float maxHp = Math.max(1.0F, t.m_21233_());
        float frac = Mth.m_14036_(hp / maxHp, 0.0F, 1.0F);

        g.m_280509_(x0, y0, x0 + boxW, y0 + 23, 0x9910141C);
        g.m_280509_(x0, y0, x0 + boxW, y0 + 1, 0xFF7BE8FF);
        g.m_280056_(mc.f_91062_, name, x0 + 5, y0 + 4, 0xFFF2F7FF, true);
        int dw = mc.f_91062_.m_92895_(distText);
        g.m_280056_(mc.f_91062_, distText, x0 + boxW - 5 - dw, y0 + 4, 0xFF9CDCEB, true);

        int bx0 = x0 + 5, bx1 = x0 + boxW - 5, by0 = y0 + 15, by1 = y0 + 20;
        g.m_280509_(bx0, by0, bx1, by1, 0xCC1E242E);
        int barCol = frac > 0.5F ? 0xFF5CE07B : frac > 0.25F ? 0xFFF2C14E : 0xFFE85A5A;
        int fillW = Math.round((bx1 - bx0) * frac);
        if (fillW > 0) {
            g.m_280509_(bx0, by0, bx0 + fillW, by1, barCol);
        }
    }
}
