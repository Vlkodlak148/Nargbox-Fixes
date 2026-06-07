package dev.vlkodlak.nargboxfixes;

import dev.vlkodlak.nargboxfixes.asm.OcclusionState;
import cpw.mods.fml.common.FMLLog;
import java.lang.reflect.Field;
import java.util.*;

/**
 * Daemon thread that runs all reflection-based fixes every ~50 ms (~20 TPS).
 *
 * Replaces the old TickRegistry / @ForgeSubscribe approach which was removed
 * from this FML build and caused crashes by triggering early class loading
 * of obfuscated Minecraft classes.
 *
 * CRITICAL DESIGN CONSTRAINT:
 * NO Minecraft class references in field types, method parameters, or return
 * types anywhere in this file. FML/EventBus reflect on all declared members
 * and will crash on obfuscated class names not on the bootstrap classpath.
 * All MC access is done through java.lang.reflect at runtime only.
 *
 * Fixes active every tick:
 *   BUG-1  Void fog black/purple flash at Far render distance
 *   BUG-2  Arm swing animation stuck with Slowness effect
 *   BUG-5  Potion HUD icon 1-frame flicker on expiry
 *   BUG-6  Ghost item stuck in hand after closing a container
 *   BUG-7  Particles rendering through glass/water (depth sort)
 *   BUG-9  Nametag occlusion state updated for ASM patch
 */
public class ClientEventHandler implements Runnable {

    private static final long TICK_INTERVAL_MS = 50L;
    private static final long STARTUP_WAIT_MS  = 500L;

    // All fields are plain Java types -- no MC class references
    private Object cachedMC = null;

    private Field f_mc_entityRenderer = null;
    private Field f_mc_itemRenderer   = null;
    private Field f_mc_thePlayer      = null;
    private Field f_mc_currentScreen  = null;
    private Field f_player_activePotions = null;
    private Field f_player_rotationPitch = null;

    private boolean reflectReady = false;

    // -------------------------------------------------------------------------
    // Thread entry point
    // -------------------------------------------------------------------------

    @Override
    public void run() {
        // Wait for Minecraft singleton to be available
        while (true) {
            try { Thread.sleep(STARTUP_WAIT_MS); } catch (InterruptedException e) { return; }
            try {
                Class<?> mcClass = Class.forName("net.minecraft.client.Minecraft");
                Object mc = mcClass.getMethod("getMinecraft").invoke(null);
                if (mc != null) {
                    cachedMC = mc;
                    initReflection(mc);
                    break;
                }
            } catch (Exception ignored) {}
        }

        FMLLog.info("[NargboxFixes] tick thread started");

        while (true) {
            try { Thread.sleep(TICK_INTERVAL_MS); } catch (InterruptedException e) { return; }
            try {
                applyFixes();
            } catch (Exception ignored) {
                // Never kill the thread -- individual fix errors are silent
            }
        }
    }

    private void initReflection(Object mc) {
        try {
            Class<?> cls = mc.getClass();
            f_mc_entityRenderer = Reflect.findField(cls, "entityRenderer",  "field_71428_T");
            f_mc_itemRenderer   = Reflect.findField(cls, "itemRenderer",    "field_71467_ac");
            f_mc_thePlayer      = Reflect.findField(cls, "thePlayer",       "field_71439_g");
            f_mc_currentScreen  = Reflect.findField(cls, "currentScreen",   "field_71462_r");
            reflectReady = true;
        } catch (Exception e) {
            FMLLog.warning("[NargboxFixes] ClientEventHandler.initReflection error: " + e);
        }
    }

    // -------------------------------------------------------------------------
    // Per-tick fixes
    // -------------------------------------------------------------------------

    private void applyFixes() throws Exception {
        if (!reflectReady || cachedMC == null) return;
        Object mc = cachedMC;

        fixVoidFog(mc);        // BUG-1
        fixArmSwing(mc);       // BUG-2
        fixPotionFlicker(mc);  // BUG-5
        fixGhostItem(mc);      // BUG-6
        Reflect.sortParticles(mc); // BUG-7
        OcclusionState.update();   // BUG-9
        ChunkReloadHandler.onTick(mc); // BUG-10
    }

    // BUG-1: Clamp fog colour components to [0, 1].
    //   Vanilla computes void fog colour incorrectly at Far render distance,
    //   producing values outside [0,1] that OpenGL clamps to black or wraps
    //   to purple. Clamping them here prevents the flash.
    private void fixVoidFog(Object mc) throws Exception {
        if (Reflect.F_FOG_R == null || f_mc_entityRenderer == null) return;
        Object er = f_mc_entityRenderer.get(mc);
        if (er == null) return;

        float r = Reflect.F_FOG_R.getFloat(er);
        float g = Reflect.F_FOG_G.getFloat(er);
        float b = Reflect.F_FOG_B.getFloat(er);
        boolean dirty = false;

        if (r < 0 || r > 1) { r = Math.max(0f, Math.min(1f, r)); dirty = true; }
        if (g < 0 || g > 1) { g = Math.max(0f, Math.min(1f, g)); dirty = true; }
        if (b < 0 || b > 1) { b = Math.max(0f, Math.min(1f, b)); dirty = true; }

        if (dirty) {
            Reflect.F_FOG_R.setFloat(er, r);
            Reflect.F_FOG_G.setFloat(er, g);
            Reflect.F_FOG_B.setFloat(er, b);
        }
    }

    // BUG-2: Fix arm swing pitch with Slowness.
    //   ItemRenderer stores renderArmPitch as a float but vanilla does a
    //   lossy (float)((int) pitch) cast when Slowness is active, which
    //   zeroes the pitch and freezes the arm swing animation. Re-injecting
    //   the actual rotationPitch from the player fixes it.
    private void fixArmSwing(Object mc) throws Exception {
        if (Reflect.F_ARM_PITCH == null || f_mc_itemRenderer == null || f_mc_thePlayer == null) return;
        Object ir     = f_mc_itemRenderer.get(mc);
        Object player = f_mc_thePlayer.get(mc);
        if (ir == null || player == null) return;

        if (f_player_rotationPitch == null) {
            f_player_rotationPitch = Reflect.findField(player.getClass(), "rotationPitch", "field_70125_A");
        }
        if (f_player_rotationPitch == null) return;

        float pitch = f_player_rotationPitch.getFloat(player);
        Reflect.F_ARM_PITCH.setFloat(ir, pitch);
    }

    // BUG-5: Prevent potion HUD icon 1-frame flicker on expiry.
    //   When a potion's duration reaches 0 the HUD renders for exactly one
    //   frame with duration=0, causing a blink. Clamping duration to >= 10
    //   gives the renderer time to fade cleanly.
    @SuppressWarnings("unchecked")
    private void fixPotionFlicker(Object mc) throws Exception {
        if (Reflect.F_POTION_DURATION == null || f_mc_thePlayer == null) return;
        Object player = f_mc_thePlayer.get(mc);
        if (player == null) return;

        if (f_player_activePotions == null) {
            f_player_activePotions = Reflect.findField(player.getClass(),
                "activePotionsMap", "field_70713_bk");
        }
        if (f_player_activePotions == null) return;

        Object potionsMap = f_player_activePotions.get(player);
        if (!(potionsMap instanceof Map)) return;

        for (Object effect : ((Map<?, ?>) potionsMap).values()) {
            int dur = Reflect.F_POTION_DURATION.getInt(effect);
            if (dur > 0 && dur < 10) {
                Reflect.F_POTION_DURATION.setInt(effect, 10);
            }
        }
    }

    // BUG-6: Flush ghost item when a container GUI is open.
    //   If the player closes a container while mid-drag, itemInUse can get
    //   stuck as a non-null value even after the container is gone, making
    //   the held item appear permanently in the hand. Nulling it when any
    //   GuiContainer is open fixes the stale state.
    private void fixGhostItem(Object mc) throws Exception {
        if (f_mc_currentScreen == null || f_mc_thePlayer == null || Reflect.F_ITEM_IN_HAND == null) return;
        Object screen = f_mc_currentScreen.get(mc);
        if (screen == null) return;

        // Walk the class hierarchy looking for GuiContainer
        boolean isContainer = false;
        for (Class<?> cls = screen.getClass(); cls != null; cls = cls.getSuperclass()) {
            String name = cls.getName();
            if (name.contains("GuiContainer") || name.equals("bco") || name.equals("bcs")) {
                isContainer = true;
                break;
            }
        }
        if (!isContainer) return;

        Object player = f_mc_thePlayer.get(mc);
        if (player != null) {
            Reflect.F_ITEM_IN_HAND.set(player, null);
        }
    }
}
