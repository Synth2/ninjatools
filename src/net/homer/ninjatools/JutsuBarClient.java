package net.homer.ninjatools;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Client side of the jutsu bar (JutsuBar): the jutsu items in your inventory as a bar above the jutsu panel, the
 * active one framed.
 * - Cycle key: next release; sneak + Cycle: next jutsu of the active release.
 * - HOLD RIGHT CLICK with an EMPTY hand (user 2026-11-12: "casting jutsus used to be right click"; the separate Cast
 *   key is gone): the active release goes in your hand (server swap), it's used as if right click were held (charge),
 *   let go: it's cast and your hand is empty again. Not on doors/chests/levers... (those still open), not while stunned
 *   (NinjaToolsClient cancels the click first; we skip canceled events).
 * - The active release is remembered by SLOT (+ item id to find it again if it moved): by id alone, two items of the
 *   same release (user had 2 Wind, 2 Water) made the cycle loop between two releases.
 *
 * SRG names: m_90859_ consumeClick, m_90857_ isDown, m_7249_ setDown, m_90835_ click, f_92090_ keyShift, f_92095_
 * keyUse, m_150109_ getInventory, m_8020_ getItem, f_35977_ selected, m_6117_ isUsingItem, m_21205_ getMainHandItem,
 * m_41720_ getItem, m_280480_ renderItem, m_280509_ fill, m_85446_ scaled height, f_91080_ screen.
 */
final class JutsuBarClient {
    private static final KeyMapping CYCLE = new KeyMapping("key.ninjatools.cycle_release", 46, "key.categories.ninjatools"); // .
    /** How long to wait for the server's swap before giving up. */
    private static final int WAIT = 10;

    /** The active release, by item id (kept while it moves around the inventory). */
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ninjatools/jutsubar-client");
    private static ResourceLocation active;
    private static int activeAt = -1;
    private static boolean casting;
    private static boolean used;
    private static int waited;
    private static int afterRelease = -1;
    /** Right mouse button physically down, from the raw mouse events (GLFW polling read "released" while held: the
     *  4.268.0 clip restarted the cast every ~11 ticks). */
    private static boolean rightDown;
    private static int heldTicks;
    private static int sentActive = -2;
    /** Jutsu wheel (user 2026-11-12: "holding mouse should let you see the other wheel"): tap Cycle = next release
     *  (the dial turns), HOLD it = the ring of all releases at the crosshair, flick the mouse toward one, let go = pick.
     *  Drawn over the game like ModesWheel: you keep moving, the camera holds still, the mouse only points. */
    private static final int HOLD_TICKS = 4;
    private static final float DEAD = 2.5F;
    private static final float REACH = 12.0F;
    private static final int W_INNER = 28;
    private static final int W_OUTER = 80;
    private static final int W_ICON_R = 54;
    private static boolean tracking;
    private static boolean wheelOpen;
    private static int wheelHeld;
    private static float wYaw;
    private static float wPitch;
    private static float wx;
    private static float wy;
    private static int wHover = -1;
    private static List<Integer> wSlots = new ArrayList<>();
    /** The jutsu hidden from the hotbar for this frame (put back in Post). */
    private static ItemStack hidden;

    private JutsuBarClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent.class, e -> {
            e.register(CYCLE);
        });
        MinecraftForge.EVENT_BUS.addListener(JutsuBarClient::onClientTick);
        PouchPanel.init();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, InputEvent.InteractionKeyMappingTriggered.class, JutsuBarClient::onUse);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, InputEvent.MouseButton.Pre.class, e -> {
            if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (e.getAction() == GLFW.GLFW_PRESS) {
                    rightDown = true;
                } else if (e.getAction() == GLFW.GLFW_RELEASE) {
                    rightDown = false;
                }
            }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, RenderGuiOverlayEvent.Pre.class, JutsuBarClient::hideFromHotbar);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, JutsuBarClient::wheelPoint);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, net.minecraftforge.client.event.RenderGuiEvent.Post.class,
                e -> drawWheel(e.getGuiGraphics(), Minecraft.m_91087_()));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderGuiOverlayEvent.Post.class, JutsuBarClient::restoreHotbar);
    }

    /** Pouch indexes holding jutsu items (JutsuPouch.client), in pouch order. */
    static List<Integer> slots(LocalPlayer p) {
        List<Integer> out = new ArrayList<>();
        List<ItemStack> pouch = JutsuPouch.client;
        boolean borrowed = busy() && activeAt >= 0;
        for (int i = 0; i < pouch.size(); i++) {
            if ((borrowed && i == activeAt) || JutsuBar.jutsuItem(pouch.get(i))) {
                out.add(i);   // (a lent one keeps its place in the roulette while it is in your hand)
            }
        }
        return out;
    }

    /** The pouch item at that index (empty if none). */
    static ItemStack stackAt(int i) {
        List<ItemStack> pouch = JutsuPouch.client;
        return i >= 0 && i < pouch.size() ? pouch.get(i) : ItemStack.f_41583_;
    }

    /** The active release's slot, or -1 (falls back to the first one). */
    /** A cast is running (jutsu borrowed into your hand) or its item is on the way back. */
    static boolean busy() {
        return casting || afterRelease >= 0;
    }

    static int activeSlot(LocalPlayer p) {
        if (busy()) {
            return activeAt;   // the jutsu is in your hand right now: don't re-pick by id (could jump to a duplicate)
        }
        List<Integer> s = slots(p);
        if (s.isEmpty()) {
            return -1;
        }
        if (s.contains(activeAt) && id(p, activeAt).equals(active)) {
            return activeAt;
        }
        for (int i : s) {
            if (id(p, i).equals(active)) {
                activeAt = i;
                return i;
            }
        }
        activeAt = s.get(0);
        active = id(p, activeAt);
        return activeAt;
    }

    private static ResourceLocation id(LocalPlayer p, int slot) {
        return ForgeRegistries.ITEMS.getKey(stackAt(slot).m_41720_());
    }

    /** Right click with an empty main hand starts a cast (and is eaten while one runs, so it opens nothing). */
    private static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer p = mc.f_91074_;
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || p == null || p.m_5833_()
                || !p.m_21205_().m_41619_() || mc.f_91080_ != null) {
            return;
        }
        if (casting || afterRelease >= 0) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (opensSomething(mc)) {
            return;
        }
        int slot = activeSlot(p);
        if (slot < 0) {
            return;
        }
        event.setSwingHand(false);
        event.setCanceled(true);
        casting = true;
        used = false;
        waited = 0;
        NinjaNet.sendAction(NinjaNet.CAST, slot);
        LOG.info("right-click cast: slot {} {}", slot, active);
    }

    /** Looking at a door, chest, lever, bed...: right click keeps doing that. */
    private static boolean opensSomething(Minecraft mc) {
        if (mc.f_91077_ == null || mc.f_91077_.m_6662_() != HitResult.Type.BLOCK || mc.f_91073_ == null) {
            return false;
        }
        net.minecraft.core.BlockPos pos = ((BlockHitResult) mc.f_91077_).m_82425_();
        net.minecraft.world.level.block.state.BlockState st = mc.f_91073_.m_8055_(pos);
        Block b = st.m_60734_();
        return mc.f_91073_.m_7702_(pos) != null || st.m_60750_(mc.f_91073_, pos) != null
                || b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
                || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof BedBlock || b instanceof BellBlock
                || b instanceof CraftingTableBlock || b instanceof AnvilBlock || b instanceof NoteBlock
                || b instanceof RepeaterBlock || b instanceof ComparatorBlock || b instanceof CakeBlock;
    }

    static ItemStack activeStack(LocalPlayer p) {
        if (busy() && JutsuBar.jutsuItem(p.m_21205_())) {
            return p.m_21205_();
        }
        return stackAt(activeSlot(p));
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer p = mc.f_91074_;
        if (p == null) {
            casting = false;
            return;
        }
        wheelTick(mc, p);
        if (!busy()) {
            int act = activeSlot(p);
            if (act != sentActive) {
                sentActive = act;
                NinjaNet.sendAction(NinjaNet.ACTIVE_RELEASE, act);
            }
        }
        boolean down = rightDown && mc.f_91080_ == null && p.m_6084_();
        if (busy()) {
            // no "Fire Release" name popping up over the hotbar while the item is borrowed
            ObfuscationReflectionHelper.setPrivateValue(net.minecraft.client.gui.Gui.class, mc.f_91065_, 0, "f_92993_");
        }
        if (!casting) {
            // started by onUse
        } else if (!used) {
            // Waiting for the jutsu to show up in hand, then "right click" it.
            if (JutsuBar.jutsuItem(p.m_21205_())) {
                used = true;
                heldTicks = 0;
                KeyMapping.m_90835_(mc.f_91066_.f_92095_.getKey());
                mc.f_91066_.f_92095_.m_7249_(true);
            } else if (++waited > WAIT || !down) {
                LOG.info("cast end: {} before the jutsu reached the hand ({} ticks)", down ? "timeout" : "released", waited);
                finish();
            }
        } else if (down) {
            mc.f_91066_.f_92095_.m_7249_(true);
            heldTicks++;
        } else {
            LOG.info("cast end: released after {} ticks", heldTicks);
            // Let go: vanilla releases the item (the jutsu fires); one tick later, our item back.
            mc.f_91066_.f_92095_.m_7249_(false);
            casting = false;
            afterRelease = 2;
        }
        if (afterRelease >= 0 && --afterRelease < 0) {
            NinjaNet.sendAction(NinjaNet.CAST, -1.0F);
        }
    }

    private static void finish() {
        casting = false;
        Minecraft.m_91087_().f_91066_.f_92095_.m_7249_(false);
        NinjaNet.sendAction(NinjaNet.CAST, -1.0F);
    }

    /** While a cast borrows the jutsu into your selected slot, the hotbar draws that slot empty. */
    private static void hideFromHotbar(RenderGuiOverlayEvent.Pre e) {
        if (hidden != null || !e.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()) || !busy()) {
            return;
        }
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p == null) {
            return;
        }
        Inventory inv = p.m_150109_();
        ItemStack sel = inv.m_8020_(inv.f_35977_);
        if (JutsuBar.jutsuItem(sel)) {
            hidden = sel;
            inv.m_6836_(inv.f_35977_, ItemStack.f_41583_);
        }
    }

    private static void restoreHotbar(RenderGuiOverlayEvent.Post e) {
        if (hidden == null || !e.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) {
            return;
        }
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p != null && p.m_150109_().m_8020_(p.m_150109_().f_35977_).m_41619_()) {
            p.m_150109_().m_6836_(p.m_150109_().f_35977_, hidden);
        }
        hidden = null;
    }

    /** Tap = next jutsu of the active release (user: Shift + Mouse 5 "horrible, even mid-combo"), hold = the wheel of
     *  releases, let go = pick what you point at. */
    private static void wheelTick(Minecraft mc, LocalPlayer p) {
        boolean clicked = false;
        while (CYCLE.m_90859_()) {
            clicked = true;
        }
        if (mc.f_91080_ != null || !p.m_6084_()) {
            tracking = false;
            wheelOpen = false;
            return;
        }
        if (clicked && !tracking) {
            tracking = true;
            wheelHeld = 0;
        }
        if (!tracking) {
            return;
        }
        if (CYCLE.m_90857_()) {
            if (++wheelHeld >= HOLD_TICKS && !wheelOpen && !busy()) {
                wSlots = slots(p);
                if (wSlots.size() > 1) {
                    wheelOpen = true;
                    wYaw = p.m_146908_();
                    wPitch = p.m_146909_();
                    wx = 0.0F;
                    wy = 0.0F;
                    wHover = -1;
                }
            }
            return;
        }
        tracking = false;
        if (!wheelOpen) {
            nextJutsu(p);
            return;
        }
        wheelOpen = false;
        if (wHover >= 0 && wHover < wSlots.size() && !busy()) {
            int slot = wSlots.get(wHover);
            if (JutsuBar.jutsuItem(stackAt(slot))) {
                activeAt = slot;
                active = id(p, slot);
                LOG.info("wheel pick: slot {} {}", slot, active);
            }
        }
    }

    private static double wAngle(int i, int n) {
        return i * Math.PI * 2.0D / n - Math.PI / 2.0D;
    }

    /** Right after the mouse turned the player this frame: take that turn as pointing, and undo it (ModesWheel's way). */
    private static void wheelPoint(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !wheelOpen) {
            return;
        }
        LocalPlayer p = Minecraft.m_91087_().f_91074_;
        if (p == null) {
            wheelOpen = false;
            return;
        }
        wx += p.m_146908_() - wYaw;
        wy += p.m_146909_() - wPitch;
        float len = (float) Math.sqrt(wx * wx + wy * wy);
        if (len > REACH) {
            wx *= REACH / len;
            wy *= REACH / len;
            len = REACH;
        }
        p.m_146922_(wYaw);
        p.m_146926_(wPitch);
        p.f_19859_ = wYaw;
        p.f_19860_ = wPitch;
        int n = wSlots.size();
        if (len < DEAD || n == 0) {
            wHover = -1;
            return;
        }
        double a = Math.atan2(wy, wx) + Math.PI / 2.0D;
        double step = Math.PI * 2.0D / n;
        wHover = Math.floorMod((int) Math.round(a / step), n);
    }

    private static void drawWheel(GuiGraphics g, Minecraft mc) {
        LocalPlayer p = mc.f_91074_;
        if (!wheelOpen || p == null) {
            return;
        }
        int n = wSlots.size();
        int cx = g.m_280182_() / 2;
        int cy = g.m_280206_() / 2;
        double step = Math.PI * 2.0D / n;
        DojutsuWheelScreen.ring(g, 0.0D, Math.PI * 2.0D, W_INNER, W_OUTER, 0x78000000);
        for (int i = 0; i < n; i++) {   // thin gaps between the segments
            DojutsuWheelScreen.ring(g, wAngle(i, n) - step / 2.0D - 0.012D, 0.024D, W_INNER, W_OUTER, 0x50FFFFFF);
        }
        if (wHover >= 0) {
            DojutsuWheelScreen.ring(g, wAngle(wHover, n) - step / 2.0D, step, W_INNER, W_OUTER, 0x88FFC83C);
        }
        DojutsuWheelScreen.ring(g, 0.0D, Math.PI * 2.0D, 0, W_INNER - 3, 0x8C000000);
        for (int i = 0; i < n; i++) {
            double t = wAngle(i, n);
            float sc = i == wHover ? 1.35F : 1.0F;
            g.m_280168_().m_85836_();
            g.m_280168_().m_252880_((float) (cx + Math.cos(t) * W_ICON_R), (float) (cy + Math.sin(t) * W_ICON_R), 0.0F);
            g.m_280168_().m_85841_(sc, sc, 1.0F);
            g.m_280480_(stackAt(wSlots.get(i)), -8, -8);
            if (i != wHover) {
                g.m_280168_().m_252880_(0.0F, 0.0F, 300.0F);
                g.m_280509_(-8, -8, 8, 8, 0x30000000);
            }
            g.m_280168_().m_85849_();
        }
        // the middle: what you point at (or the current one)
        int show = wHover >= 0 ? wSlots.get(wHover) : activeSlot(p);
        ItemStack st = busy() && show == activeSlot(p) ? activeStack(p) : stackAt(show);
        net.minecraft.client.gui.Font font = mc.f_91062_;
        if (st.m_41720_() instanceof net.narutomod.item.ItemJutsu.Base item) {
            String name = releaseName(st);
            net.narutomod.item.ItemJutsu.JutsuEnum j = item.getCurrentJutsu(st);
            g.m_280137_(font, name, cx, cy - (j != null ? 9 : 4), 0xFFD040);
            if (j != null) {
                g.m_280137_(font, j.getName() + " (" + j.rank + ")", cx, cy + 2, 0xFFFFFF);
            }
        }
    }

    private static void nextJutsu(LocalPlayer p) {
        int at = activeSlot(p);
        if (at < 0) {
            p.m_5661_(net.minecraft.network.chat.Component.m_237113_("No jutsu items"), true);
            return;
        }
        NinjaNet.sendAction(NinjaNet.CYCLE_RELEASE, at);
        LOG.info("next jutsu: pouch {} {}", at, active);
    }

    /** "Fire Release (Homer_artiste)" -> "Fire Release". */
    static String releaseName(ItemStack st) {
        String name = st.m_41786_().getString();
        int cut = name.indexOf(" (");
        return cut > 0 ? name.substring(0, cut) : name;
    }

    static String castKey() {
        return "right click (empty hand)";
    }

    static String cycleKey() {
        return CYCLE.m_90863_().getString().toUpperCase();
    }

}
