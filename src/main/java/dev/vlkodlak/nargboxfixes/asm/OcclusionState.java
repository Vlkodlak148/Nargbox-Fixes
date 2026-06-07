package dev.vlkodlak.nargboxfixes.asm;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * BUG-9: Nametag occlusion state for F5 (third-person) mode.
 *
 * isOccluded() is called by the ASM-patched RenderPlayer.renderName().
 * update() is called every ~50 ms by the daemon tick thread.
 *
 * Pure reflection only -- no direct MC class references anywhere in this file.
 * This is critical: FML's bootstrap scanner loads this class early and will
 * crash if it encounters unresolvable class references.
 */
public class OcclusionState {

    private static volatile boolean occluded = false;

    /** Called by the ASM-injected guard at the top of RenderPlayer.renderName(). */
    public static boolean isOccluded() {
        return occluded;
    }

    /** Called every ~50 ms by ClientEventHandler's daemon thread. */
    public static void update() {
        try {
            // --- Get Minecraft instance ---
            Class<?> mcClass = Class.forName("net.minecraft.client.Minecraft");
            Method getmc = mcClass.getMethod("getMinecraft");
            Object mc = getmc.invoke(null);
            if (mc == null) { occluded = false; return; }

            // --- Check thirdPersonView ---
            Object gs = getField(mc, "gameSettings", "field_71474_y");
            if (gs == null) { occluded = false; return; }
            Object thirdPerson = getField(gs, "thirdPersonView", "field_74320_O");
            if (thirdPerson == null || ((Integer) thirdPerson) == 0) { occluded = false; return; }

            // --- Get player and world ---
            Object player = getField(mc, "thePlayer", "field_71439_g");
            Object world  = getField(mc, "theWorld",  "field_71441_e");
            if (player == null || world == null) { occluded = false; return; }

            // --- Get camera entity (may differ from player in F5) ---
            Object cam = getField(mc, "renderViewEntity", "field_71438_f");
            if (cam == null) cam = player;

            // --- Camera position ---
            double cx = getDouble(cam, "posX", "field_70165_t");
            double cy = getDouble(cam, "posY", "field_70163_u");
            double cz = getDouble(cam, "posZ", "field_70161_v");

            // --- Player nametag position (top of head + small offset) ---
            double px = getDouble(player, "posX", "field_70165_t");
            double py = getDouble(player, "posY", "field_70163_u");
            double pz = getDouble(player, "posZ", "field_70161_v");
            double ph = getFloat(player, "height", "field_70131_O");

            // --- Ray trace from camera to player's nametag ---
            Class<?> vec3Class = Class.forName("net.minecraft.util.Vec3");
            Method createVec = vec3Class.getMethod("createVectorHelper",
                double.class, double.class, double.class);
            Object from = createVec.invoke(null, cx, cy, cz);
            Object to   = createVec.invoke(null, px, py + ph + 0.25, pz);

            // Find rayTraceBlocks method (func_72933_a / a)
            Method rayTrace = findMethod(world.getClass(), vec3Class, vec3Class,
                "rayTraceBlocks", "func_72933_a", "a");
            if (rayTrace == null) { occluded = false; return; }

            Object hit = rayTrace.invoke(world, from, to);
            if (hit == null) { occluded = false; return; }

            // typeOfHit: 0 = MISS (block), 1 = ENTITY -- in 1.4.7 it is an int field
            Field fType = findField(hit.getClass(), "typeOfHit", "field_72313_a");
            if (fType == null) { occluded = false; return; }

            Object typeVal = fType.get(hit);
            if (typeVal instanceof Integer) {
                occluded = ((Integer) typeVal) == 0;
            } else {
                // Later versions use an enum -- check ordinal
                occluded = (((Enum<?>) typeVal).ordinal() == 0);
            }
        } catch (Exception e) {
            occluded = false;
        }
    }

    // -------------------------------------------------------------------------
    // Reflection helpers
    // -------------------------------------------------------------------------

    private static Object getField(Object obj, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f == null) return null;
        try { return f.get(obj); } catch (Exception e) { return null; }
    }

    private static double getDouble(Object obj, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f == null) return 0;
        try { return f.getDouble(obj); } catch (Exception e) { return 0; }
    }

    private static float getFloat(Object obj, String... names) {
        Field f = findField(obj.getClass(), names);
        if (f == null) return 0;
        try { return f.getFloat(obj); } catch (Exception e) { return 0; }
    }

    static Field findField(Class<?> cls, String... names) {
        for (String name : names) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        Class<?> parent = cls.getSuperclass();
        if (parent != null && parent != Object.class) return findField(parent, names);
        return null;
    }

    private static Method findMethod(Class<?> cls, Class<?> p1, Class<?> p2, String... names) {
        for (String name : names) {
            try { return cls.getMethod(name, p1, p2); } catch (NoSuchMethodException ignored) {}
        }
        Class<?> parent = cls.getSuperclass();
        if (parent != null && parent != Object.class) return findMethod(parent, p1, p2, names);
        return null;
    }
}
