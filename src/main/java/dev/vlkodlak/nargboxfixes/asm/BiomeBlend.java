package dev.vlkodlak.nargboxfixes.asm;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * BUG-8: Biome blending helper called by the patched WorldRenderer.
 *
 * The method signature uses Object instead of World/BiomeGenBase to avoid
 * loading obfuscated MC classes at class-load time (which would crash FML's
 * early-bootstrap class scanner).
 *
 * Strategy: sample a 3x3 neighbourhood of biome coordinates and return
 * whichever biome ID appears most often (majority vote). This eliminates
 * the hard colour seam at chunk borders visible in vanilla.
 */
public class BiomeBlend {

    private static Method m_getBiomeGenForCoords = null;
    private static Field  f_biomeID              = null;
    private static boolean initDone = false;

    private static synchronized void init(Object world) {
        if (initDone) return;
        initDone = true;
        try {
            Class<?> worldClass = world.getClass();
            // Walk superclasses to find the method (works with both obf and deobf)
            while (worldClass != null) {
                for (Method m : worldClass.getDeclaredMethods()) {
                    // getBiomeGenForCoords takes (int, int) and returns a biome object
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length == 2 && p[0] == int.class && p[1] == int.class) {
                        Class<?> ret = m.getReturnType();
                        String retName = ret.getSimpleName();
                        if (retName.contains("Biome") || retName.length() <= 3) {
                            m.setAccessible(true);
                            m_getBiomeGenForCoords = m;
                            // Cache biomeID field from the return type
                            try {
                                f_biomeID = ret.getDeclaredField("biomeID");
                                f_biomeID.setAccessible(true);
                            } catch (NoSuchFieldException e) {
                                for (Field f : ret.getDeclaredFields()) {
                                    if (f.getType() == int.class) {
                                        f.setAccessible(true);
                                        f_biomeID = f;
                                        break;
                                    }
                                }
                            }
                            break;
                        }
                    }
                }
                if (m_getBiomeGenForCoords != null) break;
                worldClass = worldClass.getSuperclass();
            }
        } catch (Exception e) {
            System.err.println("[NargboxFixes] BiomeBlend.init failed: " + e);
        }
    }

    /**
     * Called from the ASM-patched WorldRenderer in place of world.getBiomeGenAt(x, z).
     * The patched call pushes 'world' (which was already on the stack as INVOKEVIRTUAL
     * receiver) plus x and z, so our signature is (Object world, int x, int z).
     */
    public static Object get(Object world, int x, int z) {
        if (world == null) return null;
        if (!initDone) init(world);
        if (m_getBiomeGenForCoords == null) return null;

        try {
            int[] votes = new int[256];
            Object winner = null;
            int best = -1;

            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Object biome = m_getBiomeGenForCoords.invoke(world, x + dx * 8, z + dz * 8);
                    if (biome == null) continue;
                    int id = 0;
                    if (f_biomeID != null) {
                        id = f_biomeID.getInt(biome);
                    }
                    if (id < 0 || id >= 256) continue;
                    votes[id]++;
                    if (votes[id] > best) {
                        best = votes[id];
                        winner = biome;
                    }
                }
            }
            return winner != null ? winner : m_getBiomeGenForCoords.invoke(world, x, z);
        } catch (Exception e) {
            try {
                return m_getBiomeGenForCoords.invoke(world, x, z);
            } catch (Exception e2) {
                return null;
            }
        }
    }
}
