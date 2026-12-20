package net.homer.ninjatools;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * The Modes wheel: hold the menu key (N) mid-fight, flick the mouse toward a mode, let go to switch it. It is drawn over
 * the game (not a screen), so you keep moving; the camera holds still while it is up and the mouse only points. A tap
 * of the key still opens the menu.
 *
 * SRG names: m_146908_ getYRot, m_146909_ getXRot, m_146922_ setYRot, m_146926_ setXRot, f_19859_ yRotO, f_19860_ xRotO,
 * m_90857_ isDown, m_90859_ consumeClick, m_280509_ fill, m_280056_ drawString, m_280137_ drawCenteredString.
 */
final class ModesWheel {
    /** Held this long (ticks) it is the wheel, shorter is a tap (the menu). */
    private static final int HOLD_TICKS = 4;
    /** Mouse travel (degrees of would-be turn) before a mode is pointed at, and the most it counts. */
    private static final float DEAD = 2.5F;
    private static final float REACH = 12.0F;
    private static final int RX = 130;
    private static final int RY = 74;
    private static final int CARD_W = 88;
    private static final int CARD_H = 28;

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
    /** The key that brought the wheel up (N or the Mode key), and whether a pick goes into Mode slot 1. */
    private static KeyMapping owner;
    private static int slotPick;

    private ModesWheel() {
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, ModesWheel::onRenderTick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class, ModesWheel::onRenderGui);
    }

    /** The modes in wheel order (Modes.GROUPS), clockwise from the top. */
    private static int[] order() {
        int n = 0;
        for (Object[] g : Modes.GROUPS) {
            n += ((int[]) g[1]).length;
        }
        int[] out = new int[n];
        int i = 0;
        for (Object[] g : Modes.GROUPS) {
            for (int id : (int[]) g[1]) {
                out[i++] = id;
            }
        }
        return out;
    }

    private static double angleOf(int slot, int n) {
        return slot * Math.PI * 2.0D / n - Math.PI / 2.0D;
    }

    /**
     * Each client tick, per key: a tap runs `onTap`, holding brings up the wheel, letting go SELECTS the mode you point
     * at into Mode slot `toSlot` (0 = Mode 1, 1 = Mode 2). It never transforms (user 2026-11-12: "only something where
     * you select the modes and you have keys to transform"): the Mode keys do that.
     */
    static void tick(Minecraft mc, KeyMapping key, Runnable onTap, int toSlot) {
        boolean clicked = false;
        while (key.m_90859_()) {
            clicked = true;
        }
        if (mc.f_91074_ == null || mc.f_91080_ != null) {
            tracking = false;
            open = false;
            return;
        }
        if (clicked && !tracking) {
            tracking = true;
            held = 0;
            owner = key;
            slotPick = toSlot;
        }
        if (!tracking || owner != key) {
            return;
        }
        if (key.m_90857_()) {
            held++;
            if (held >= HOLD_TICKS && !open) {
                open = true;
                yaw = mc.f_91074_.m_146908_();
                pitch = mc.f_91074_.m_146909_();
                px = 0.0F;
                py = 0.0F;
                hovered = -1;
                NinjaNet.sendAction(NinjaNet.MODES, -1.0F);
            }
            return;
        }
        tracking = false;
        if (!open) {
            onTap.run();
            return;
        }
        open = false;
        if (hovered >= 0 && NinjaToolsClient.modesAvailable >= 0 && (NinjaToolsClient.modesAvailable & 1 << hovered) != 0) {
            NinjaNet.sendAction(NinjaNet.MODE_SLOT, (float) (1000 + slotPick * 100 + hovered));
        }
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
        int[] ids = order();
        if (len < DEAD) {
            hovered = -1;
            return;
        }
        double a = Math.atan2(py, px);
        double best = Double.MAX_VALUE;
        for (int i = 0; i < ids.length; i++) {
            double t = angleOf(i, ids.length);
            double cx = Math.cos(t) * RX;
            double cy = Math.sin(t) * RY;
            double d = Math.abs(Math.atan2(Math.sin(a - Math.atan2(cy, cx)), Math.cos(a - Math.atan2(cy, cx))));
            if (d < best) {
                best = d;
                hovered = ids[i];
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
        int avail = NinjaToolsClient.modesAvailable;
        int active = NinjaToolsClient.modesActive & 0xFFFF;
        int[] ids = order();
        // The middle: what you point at.
        g.m_280509_(cx - 54, cy - 15, cx + 54, cy + 15, 0xB0101014);
        if (hovered >= 0) {
            boolean on = avail >= 0 && (active & 1 << hovered) != 0;
            boolean can = avail >= 0 && (avail & 1 << hovered) != 0;
            g.m_280137_(font, Modes.SHORT[hovered], cx, cy - 11, 0xFFFFFF);
            g.m_280137_(font, on ? "let go: OFF" : can ? "let go: ON" : "locked", cx, cy + 2, on ? 0xFFAA00 : can ? 0x55FF55 : 0xFF7777);
        } else {
            g.m_280137_(font, "MODES", cx, cy - 4, 0xFF5533);
        }
        for (int i = 0; i < ids.length; i++) {
            int id = ids[i];
            double t = angleOf(i, ids.length);
            int x = cx + (int) Math.round(Math.cos(t) * RX) - CARD_W / 2;
            int y = cy + (int) Math.round(Math.sin(t) * RY) - CARD_H / 2;
            boolean on = avail >= 0 && (active & 1 << id) != 0;
            boolean can = avail >= 0 && (avail & 1 << id) != 0;
            card(g, font, x, y, CARD_W, CARD_H, id, on, can, avail < 0, id == hovered, false);
        }
        // Where the mouse points.
        int dx = cx + Math.round(px / REACH * 40.0F);
        int dy = cy + Math.round(py / REACH * 40.0F);
        g.m_280509_(dx - 1, dy - 1, dx + 2, dy + 2, 0xFFFF5533);
        if (hovered >= 0 && avail >= 0 && (avail & 1 << hovered) == 0) {
            g.m_280137_(font, "needs " + Modes.INFO[hovered][1], cx, cy + 22, 0xFF7777);
        }
    }

    /**
     * A mode's card (the Modes tab's too): name, a coloured ON / READY / LOCKED, and, if `withNeed` and it is locked,
     * what it needs cut to fit.
     */
    static void card(GuiGraphics g, Font font, int x, int y, int w, int h, int id, boolean on, boolean can, boolean unknown,
            boolean hot, boolean withNeed) {
        int bg = on ? 0xF02E1216 : !can ? 0xD0141418 : hot ? 0xF0303040 : 0xE01C1C24;
        int edge = on ? 0xFFFF5533 : hot && can ? 0xFFDDDDDD : hot ? 0xFF884444 : 0xFF40404C;
        g.m_280509_(x, y, x + w, y + h, bg);
        g.m_280509_(x, y, x + w, y + 1, edge);
        g.m_280509_(x, y + h - 1, x + w, y + h, edge);
        g.m_280509_(x, y, x + 1, y + h, edge);
        g.m_280509_(x + w - 1, y, x + w, y + h, edge);
        if (on) {
            g.m_280509_(x + 1, y + 1, x + 3, y + h - 1, 0xFFFF5533);
        }
        g.m_280056_(font, fit(font, Modes.SHORT[id], w - 12), x + 6, y + 5, can ? 0xFFFFFF : 0x8A8A94, false);
        String status = unknown ? "..." : on ? "ON" : can ? "READY" : "LOCKED";
        int color = unknown ? 0xAAAAAA : on ? 0xFFAA00 : can ? 0x55FF55 : 0xFF7777;
        int sy = y + 16;
        g.m_280509_(x + 6, sy + 1, x + 11, sy + 6, 0xFF000000 | color);
        if (!on && can) {
            g.m_280509_(x + 7, sy + 2, x + 10, sy + 5, bg | 0xFF000000);
        }
        g.m_280056_(font, status, x + 15, sy, color, false);
        if (withNeed && !unknown && !can) {
            g.m_280056_(font, fit(font, "needs " + Modes.INFO[id][1], w - 12), x + 6, y + 28, 0x8A8A94, false);
        }
    }

    static String fit(Font font, String text, int width) {
        if (width <= 0 || font.m_92895_(text) <= width) {
            return text;
        }
        return font.m_92834_(text, Math.max(0, width - font.m_92895_("..."))) + "...";
    }
}
