package net.homer.ninjatools;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Kaguya's Dimension wheel (user 2026-11-18): in Ten Tails stage 3 ONLY, hold the Dimension key, flick the mouse toward a
 * world, let go to go there (works like ModesWheel: drawn over the game, camera holds still, the mouse only points).
 * Inside a Kaguya world it lists the other worlds + RETURN. Not in stage 3, the key works as before (Moon, Amenotejikara,
 * Edo Tensei). A tap in stage 3 still sends a plain press (sneak + tap = return). Server side: Kaguya.key.
 *
 * SRG names: m_146908_ getYRot, m_146909_ getXRot, m_146922_ setYRot, m_146926_ setXRot, f_19859_ yRotO, f_19860_ xRotO,
 * m_90857_ isDown, m_90859_ consumeClick, m_280509_ fill, m_280137_ drawCenteredString, m_6144_ isShiftKeyDown,
 * f_91073_ level, m_46472_ dimension, m_135782_ location, m_135827_ namespace, m_135815_ path.
 */
final class DimensionWheel {
    private static final int HOLD_TICKS = 4;
    private static final float DEAD = 2.5F;
    private static final float REACH = 12.0F;
    private static final int RX = 120;
    private static final int RY = 70;
    private static final int CARD_W = 96;
    private static final int CARD_H = 28;
    /** Same order as Kaguya.WORLDS; index 5 = RETURN. */
    private static final String[] PATHS = {"kaguya_lava", "kaguya_ice", "kaguya_desert", "kaguya_gravity", "kaguya_tsb"};
    private static final String[] NAMES = {"LAVA", "ICE", "DESERT", "GRAVITY", "A NEW SPACE", "RETURN"};
    private static final String[] INFO = {"only you resist fire", "they freeze", "sandstorm, you vanish", "they're pinned down",
            "giant Truth-Seeking Ball", "everyone goes back"};
    private static final int[] COLORS = {0xFF7A3A, 0x9FE3FF, 0xE8C27A, 0xC9A0FF, 0xFF9966, 0xFFFFFF};
    private static final int RETURN = 5;

    private static boolean tracking;
    private static boolean open;

    static boolean isOpen() {
        return open;
    }
    private static int held;
    private static float yaw;
    private static float pitch;
    private static float px;
    private static float py;
    private static int hovered = -1;
    private static int[] options = new int[0];

    private DimensionWheel() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, DimensionWheel::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, DimensionWheel::onRenderGui);
    }

    /** The Kaguya world you are in (index into PATHS), or -1. */
    private static int currentWorld(Minecraft mc) {
        if (mc.f_91073_ == null) {
            return -1;
        }
        ResourceLocation id = mc.f_91073_.m_46472_().m_135782_();
        if (!"ninjatools".equals(id.m_135827_())) {
            return -1;
        }
        for (int i = 0; i < PATHS.length; i++) {
            if (PATHS[i].equals(id.m_135815_())) {
                return i;
            }
        }
        return -1;
    }

    private static int[] buildOptions(Minecraft mc) {
        int here = currentWorld(mc);
        if (here < 0) {
            return new int[] {0, 1, 2, 3, 4};
        }
        int[] out = new int[PATHS.length];
        int n = 0;
        out[n++] = RETURN;
        for (int i = 0; i < PATHS.length; i++) {
            if (i != here) {
                out[n++] = i;
            }
        }
        return out;
    }

    private static void sendPress(LocalPlayer p) {
        NinjaNet.sendAction(NinjaNet.DIMENSION, p.m_6144_() ? 1.0F : 0.0F);
    }

    /** Each client tick (replaces the plain Dimension key loop). */
    static void tick(Minecraft mc, KeyMapping key) {
        boolean clicked = false;
        while (key.m_90859_()) {
            clicked = true;
        }
        LocalPlayer p = mc.f_91074_;
        if (p == null || mc.f_91080_ != null || !NinjaCombat.enabled.get()) {
            tracking = false;
            open = false;
            return;
        }
        if (clicked && !tracking) {
            if (TenTailsLook.stageOf(p) != 3) {
                sendPress(p);   // not stage 3: the key does what it always did
                return;
            }
            tracking = true;
            held = 0;
        }
        if (!tracking) {
            return;
        }
        if (key.m_90857_()) {
            held++;
            if (held >= HOLD_TICKS && !open) {
                open = true;
                yaw = p.m_146908_();
                pitch = p.m_146909_();
                px = 0.0F;
                py = 0.0F;
                hovered = -1;
                options = buildOptions(mc);
            }
            return;
        }
        tracking = false;
        if (!open) {
            sendPress(p);
            return;
        }
        open = false;
        if (hovered == RETURN) {
            NinjaNet.sendAction(NinjaNet.DIMENSION, (float) Kaguya.PICK_RETURN);
        } else if (hovered >= 0) {
            NinjaNet.sendAction(NinjaNet.DIMENSION, (float) (Kaguya.PICK_WORLD + hovered));
        }
    }

    private static double angleOf(int slot, int n) {
        return slot * Math.PI * 2.0D / n - Math.PI / 2.0D;
    }

    /** Right after the mouse turned the player this frame: take that turn as pointing, and undo it. */
    private static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !open) {
            return;
        }
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p == null) {
            open = false;
            return;
        }
        px += p.m_146908_() - yaw;
        py += p.m_146909_() - pitch;
        float len = (float) Math.sqrt(px * px + py * py);
        if (len > REACH) {
            px *= REACH / len;
            py *= REACH / len;
            len = REACH;
        }
        p.m_146922_(yaw);
        p.m_146926_(pitch);
        p.f_19859_ = yaw;
        p.f_19860_ = pitch;
        if (len < DEAD) {
            hovered = -1;
            return;
        }
        double a = Math.atan2(py, px);
        double best = Double.MAX_VALUE;
        for (int i = 0; i < options.length; i++) {
            double t = angleOf(i, options.length);
            double ca = Math.atan2(Math.sin(t) * RY, Math.cos(t) * RX);
            double d = Math.abs(Math.atan2(Math.sin(a - ca), Math.cos(a - ca)));
            if (d < best) {
                best = d;
                hovered = options[i];
            }
        }
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        if (!open) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.f_91062_;
        int cx = g.m_280182_() / 2;
        int cy = g.m_280206_() / 2;
        g.m_280509_(cx - 54, cy - 15, cx + 54, cy + 15, 0xB0100814);
        if (hovered >= 0) {
            g.m_280137_(font, NAMES[hovered], cx, cy - 11, COLORS[hovered]);
            g.m_280137_(font, "let go: " + (hovered == RETURN ? "return" : "go"), cx, cy + 2, 0x55FF55);
        } else {
            g.m_280137_(font, "DIMENSIONS", cx, cy - 4, 0xC9A0FF);
        }
        for (int i = 0; i < options.length; i++) {
            int id = options[i];
            double t = angleOf(i, options.length);
            int x = cx + (int) Math.round(Math.cos(t) * RX) - CARD_W / 2;
            int y = cy + (int) Math.round(Math.sin(t) * RY) - CARD_H / 2;
            boolean hot = id == hovered;
            int bg = hot ? 0xF0302040 : 0xE01A1424;
            int edge = hot ? 0xFF000000 | COLORS[id] : 0xFF40364C;
            g.m_280509_(x, y, x + CARD_W, y + CARD_H, bg);
            g.m_280509_(x, y, x + CARD_W, y + 1, edge);
            g.m_280509_(x, y + CARD_H - 1, x + CARD_W, y + CARD_H, edge);
            g.m_280509_(x, y, x + 1, y + CARD_H, edge);
            g.m_280509_(x + CARD_W - 1, y, x + CARD_W, y + CARD_H, edge);
            g.m_280137_(font, NAMES[id], x + CARD_W / 2, y + 5, COLORS[id]);
            g.m_280137_(font, ModesWheel.fit(font, INFO[id], CARD_W - 8), x + CARD_W / 2, y + 16, 0x9A92A4);
        }
        int dx = cx + Math.round(px / REACH * 40.0F);
        int dy = cy + Math.round(py / REACH * 40.0F);
        g.m_280509_(dx - 1, dy - 1, dx + 2, dy + 2, 0xFFC9A0FF);
    }
}
