package dev.vlkodlak.nargboxfixes;

import cpw.mods.fml.common.FMLLog;
import java.lang.reflect.Field;
import java.util.*;

/**
 * Central reflection cache and fix implementations for runtime (non-ASM) bugs.
 *
 * CRITICAL DESIGN CONSTRAINT:
 * No Minecraft class references in field types, method parameters, or return types.
 * FML's EventBus scans all declared members at registration time and will throw
 * NoClassDefFoundError if it encounters an obfuscated MC class name.
 * All MC access is done purely through java.lang.reflect at runtime.
 */
public class Reflect {

    // BUG-1: Fog colour fields in EntityRenderer
    public static Field F_FOG_R, F_FOG_G, F_FOG_B;

    // BUG-2: Arm swing pitch in ItemRenderer
    public static Field F_ARM_PITCH;

    // BUG-5: Potion effect duration in PotionEffect
    public static Field F_POTION_DURATION;

    // BUG-6: Item in use/hand in EntityClientPlayerMP
    public static Field F_ITEM_IN_HAND;

    // BUG-7: Particle layers list in EffectRenderer
    public static Field F_FX_LAYERS;

    // BUG-7: Camera position from ActiveRenderInfo (static fields)
    public static Field F_OBJ_X, F_OBJ_Y, F_OBJ_Z;

    public static boolean initialized = false;

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            // BUG-1
            Class<?> er = Class.forName("net.minecraft.client.renderer.EntityRenderer");
            F_FOG_R = findField(er, "fogColorRed",   "field_78529_S");
            F_FOG_G = findField(er, "fogColorGreen", "field_78527_T");
            F_FOG_B = findField(er, "fogColorBlue",  "field_78528_U");

            // BUG-2
            Class<?> ir = Class.forName("net.minecraft.client.renderer.ItemRenderer");
            F_ARM_PITCH = findField(ir, "renderArmPitch", "field_78451_a");

            // BUG-5
            Class<?> pe = Class.forName("net.minecraft.potion.PotionEffect");
            F_POTION_DURATION = findField(pe, "duration", "field_76460_b");

            // BUG-6 -- item in use/hand field
            Class<?> pl = Class.forName("net.minecraft.client.entity.EntityClientPlayerMP");
            F_ITEM_IN_HAND = findField(pl, "itemInUse", "field_71079_bU", "itemInHand", "field_71086_bS");

            // BUG-7 -- particle layers
            Class<?> efr = Class.forName("net.minecraft.client.renderer.entity.EffectRenderer");
            F_FX_LAYERS = findField(efr, "fxLayers", "field_78876_b");

            // BUG-7 -- ActiveRenderInfo camera position (static fields)
            Class<?> ari = Class.forName("net.minecraft.client.renderer.ActiveRenderInfo");
            F_OBJ_X = findField(ari, "objectX", "field_78730_m");
            F_OBJ_Y = findField(ari, "objectY", "field_78728_n");
            F_OBJ_Z = findField(ari, "objectZ", "field_78729_o");

            FMLLog.info("[NargboxFixes] Reflect: all fields cached");
        } catch (Exception e) {
            FMLLog.warning("[NargboxFixes] Reflect.init error: " + e);
        }
    }

    /**
     * BUG-7: Sort each particle layer back-to-front by distance to camera.
     * Prevents particles from rendering on top of glass/water incorrectly.
     */
    @SuppressWarnings("unchecked")
    public static void sortParticles(Object mc) {
        if (F_FX_LAYERS == null || F_OBJ_X == null) return;
        try {
            Field fEfr = findField(mc.getClass(), "effectRenderer", "field_71454_E");
            if (fEfr == null) return;
            Object efr = fEfr.get(mc);
            if (efr == null) return;

            List<Object>[] layers = (List<Object>[]) F_FX_LAYERS.get(efr);
            if (layers == null) return;

            final double cx = F_OBJ_X.getFloat(null);
            final double cy = F_OBJ_Y.getFloat(null);
            final double cz = F_OBJ_Z.getFloat(null);

            Field fPX = null, fPY = null, fPZ = null;

            for (List<Object> layer : layers) {
                if (layer == null || layer.size() < 2) continue;
                if (fPX == null) {
                    Class<?> fxClass = layer.get(0).getClass();
                    fPX = findField(fxClass, "posX", "field_70165_t");
                    fPY = findField(fxClass, "posY", "field_70163_u");
                    fPZ = findField(fxClass, "posZ", "field_70161_v");
                }
                if (fPX == null) return;
                final Field fpx = fPX, fpy = fPY, fpz = fPZ;
                Collections.sort(layer, new Comparator<Object>() {
                    public int compare(Object a, Object b) {
                        try {
                            double ax = fpx.getDouble(a) - cx, ay = fpy.getDouble(a) - cy, az = fpz.getDouble(a) - cz;
                            double bx = fpx.getDouble(b) - cx, by = fpy.getDouble(b) - cy, bz = fpz.getDouble(b) - cz;
                            return Double.compare(bx*bx + by*by + bz*bz, ax*ax + ay*ay + az*az);
                        } catch (Exception e) { return 0; }
                    }
                });
            }
        } catch (Exception ignored) {}
    }

    /** Find a field by trying multiple names (deobf, SRG, obf). Walks superclasses. */
    public static Field findField(Class<?> cls, String... names) {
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
}
