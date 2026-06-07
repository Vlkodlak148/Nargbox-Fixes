package dev.vlkodlak.nargboxfixes;

import cpw.mods.fml.common.FMLLog;
import org.lwjgl.input.Keyboard;
import java.lang.reflect.Method;

/**
 * BUG-10: Missing chunk rendering (OptiFine) + ghost blocks.
 *
 * Pressing G calls RenderGlobal#loadRenderers() via reflection, which forces
 * a full chunk re-render -- the same operation the game performs when you
 * change render distance in video settings. All chunk VBOs/display lists are
 * flushed and queued for re-render. Ghost blocks are also cleared because the
 * server re-sends all block data on the next chunk load cycle.
 *
 * Called from ClientEventHandler daemon thread every ~50 ms.
 *
 * CRITICAL DESIGN CONSTRAINT:
 * No Minecraft class references in field/method signatures. All MC access
 * goes through java.lang.reflect at runtime only (same rule as Reflect.java).
 */
public class ChunkReloadHandler {

    // LWJGL keycode for G
    private static final int KEY_G = 0x22;

    // 500 ms cooldown -- prevents repeated triggers on one keypress
    private static final long COOLDOWN_MS = 500L;

    private static boolean wasDown   = false;
    private static long    lastFire   = 0L;

    // Cached reflection targets (filled on first successful call)
    private static Method  m_loadRenderers    = null;
    private static boolean methodSearchDone   = false;

    /**
     * Poll keyboard state. Must be called from the daemon thread every tick.
     * mc is the Minecraft singleton (Object to avoid class-ref constraint).
     */
    public static void onTick(Object mc) {
        try {
            boolean isDown = Keyboard.isKeyDown(KEY_G);
            if (isDown && !wasDown) {
                long now = System.currentTimeMillis();
                if (now - lastFire >= COOLDOWN_MS) {
                    lastFire = now;
                    reloadChunks(mc);
                }
            }
            wasDown = isDown;
        } catch (Exception ignored) {}
    }

    private static void reloadChunks(Object mc) {
        try {
            // Get renderGlobal field from Minecraft
            java.lang.reflect.Field fRG = Reflect.findField(
                mc.getClass(), "renderGlobal", "field_71438_f");
            if (fRG == null) {
                FMLLog.warning("[NargboxFixes] ChunkReload: renderGlobal field not found");
                return;
            }
            Object renderGlobal = fRG.get(mc);
            if (renderGlobal == null) return;

            // Cache loadRenderers() method on first use
            if (!methodSearchDone) {
                methodSearchDone = true;
                m_loadRenderers = findMethod(renderGlobal.getClass(),
                    "loadRenderers", "func_72712_a");
                if (m_loadRenderers != null) {
                    m_loadRenderers.setAccessible(true);
                }
            }

            if (m_loadRenderers == null) {
                FMLLog.warning("[NargboxFixes] ChunkReload: loadRenderers method not found");
                return;
            }

            m_loadRenderers.invoke(renderGlobal);
            FMLLog.info("[NargboxFixes] BUG-10: chunks reloaded (G)");
        } catch (Exception e) {
            FMLLog.warning("[NargboxFixes] ChunkReload error: " + e);
        }
    }

    /** Try method names in order, walk superclasses. No-arg methods only. */
    private static Method findMethod(Class<?> cls, String... names) {
        for (String name : names) {
            try { return cls.getDeclaredMethod(name); }
            catch (NoSuchMethodException ignored) {}
        }
        Class<?> parent = cls.getSuperclass();
        if (parent != null && parent != Object.class) return findMethod(parent, names);
        return null;
    }
}
