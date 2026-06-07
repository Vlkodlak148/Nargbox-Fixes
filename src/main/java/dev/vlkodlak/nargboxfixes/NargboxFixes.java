package dev.vlkodlak.nargboxfixes;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLInitializationEvent;

/**
 * NargboxFixes -- client-side bug fix mod for Nargbox 1.4.7 modpack.
 *
 * Must be placed in coremods/ (not mods/) so FML reads the MANIFEST.MF
 * FMLCorePlugin entry before the game starts.
 *
 * Fixes:
 *   BUG-1  Void fog black/purple flash at Far render distance
 *   BUG-2  Arm swing animation stuck when Slowness is active
 *   BUG-4  Chat scroll resets to bottom on every new message (ASM)
 *   BUG-5  Potion HUD icon flickers on expiry
 *   BUG-6  Ghost item stuck in hand after closing containers
 *   BUG-7  Particles render through glass/water
 *   BUG-8  Sky colour seam at chunk borders (ASM biome blending)
 *   BUG-9  Player nametag clips through walls in F5 mode (ASM + ray-cast)
 *   BUG-10 Missing chunk rendering (OptiFine) + ghost blocks -- press G to reload
 *   Skin   BetaCraft proxy enabled for correct skin display
 */
@Mod(
    modid      = "NargboxFixes",
    name       = "NargboxFixes",
    version    = "1.1.0",
    dependencies     = "required-after:Forge",
    clientSideOnly   = true
)
public class NargboxFixes {

    @Mod.PreInit
    public void preInit(FMLPreInitializationEvent event) {
        // BetaCraft proxy: set system properties before any HTTP skin/auth request.
        // Equivalent to JVM args: -Dhttp.proxyHost=betacraft.uk -Dhttp.proxyPort=11707
        // Only set if not already configured (respects user overrides).
        if (System.getProperty("http.proxyHost") == null) {
            System.setProperty("http.proxyHost", "betacraft.uk");
            System.setProperty("http.proxyPort", "11707");
            System.setProperty("java.util.Arrays.useLegacyMergeSort", "true");
            FMLLog.info("[NargboxFixes] BetaCraft proxy enabled (betacraft.uk:11707)");
        } else {
            FMLLog.info("[NargboxFixes] BetaCraft proxy already set, skipping");
        }

        // Initialise reflection cache early so tick thread doesn't have to race
        Reflect.init();
    }

    @Mod.Init
    public void init(FMLInitializationEvent event) {
        // Start the daemon tick thread.
        // We avoid TickRegistry (removed from this FML build) and @ForgeSubscribe
        // (causes EventBus to load obfuscated MC classes at registration, crashing
        // on server join). A plain daemon thread polling every 50 ms is safe and
        // works on any FML version.
        Thread t = new Thread(new ClientEventHandler(), "NargboxFixes-tick");
        t.setDaemon(true);
        t.start();
        FMLLog.info("[NargboxFixes] all client handlers registered");
    }
}
