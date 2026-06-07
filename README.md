# NargboxFixes

A Forge coremod for **Minecraft 1.4.7** that fixes every known client-side bug in the **Nargbox** modpack and automatically enables the BetaCraft proxy for correct skin display.

> Companion mod to [vlkodlaks-server-loader](https://github.com/Vlkodlak148/vlkodlaks-server-loader).

---

## Bugs fixed

| Bug | Description | Fix method |
|-----|-------------|------------|
| **BUG-1** | Void fog flashes black/purple at Far render distance | Reflection: clamp fog RGB to [0, 1] every tick |
| **BUG-2** | Arm swing animation freezes when Slowness is active | Reflection: re-inject correct `renderArmPitch` every tick |
| **BUG-4** | Chat scroll resets to bottom on every new message | ASM: guard in `GuiNewChat.printChatMessageWithOptionalDeletion` |
| **BUG-5** | Potion HUD icon flickers for 1 frame on expiry | Reflection: clamp `PotionEffect.duration` to >= 10 |
| **BUG-6** | Ghost item stuck in hand after closing a container | Reflection: flush `itemInUse` when any `GuiContainer` is open |
| **BUG-7** | Particles render through glass and water surfaces | Reflection: depth-sort particle layers back-to-front every tick |
| **BUG-8** | Sky colour seam visible at chunk borders | ASM: redirect `getBiomeGenAt()` to 3x3 neighbourhood vote |
| **BUG-9** | Player nametag clips through walls in F5 mode | ASM + reflection: ray-cast occlusion check, early-return guard |
| **BUG-10** | Missing chunks (OptiFine) + ghost blocks | Press **G** to call `RenderGlobal#loadRenderers()` via reflection -- forces full chunk re-render |
| **Skins** | Player skins show as Steve (auth broken on old MC) | `System.setProperty` BetaCraft proxy at preInit |

---

## Requirements

- **Minecraft 1.4.7** with **Forge 6.6.2.534** (the Nargbox modpack)
- **Java 8** to run the game (`openjdk-8-jdk`)
- **Java 8** to build from source

---

## Install

Download `NargboxFixes-1.0.0.jar` from [Releases](../../releases) and place it in:

```
.nargbox 1.4.7/.minecraft/coremods/NargboxFixes-1.0.0.jar
```

> **Important:** It must go in `coremods/`, not `mods/`.  
> FML only reads the `FMLCorePlugin` manifest entry for jars in `coremods/`.

**Expected log output on launch:**

```
[NargboxFixes] BetaCraft proxy enabled (betacraft.uk:11707)
[NargboxFixes] all client handlers registered
[NargboxFixes] tick thread started
```

---

## Building from source

```bash
git clone https://github.com/Vlkodlak148/NargboxFixes
cd NargboxFixes

# Requires Java 8 and your Nargbox modpack zip
bash build.sh /path/to/Nargbox.1.4.7.BetaX.zip
```

Output: `NargboxFixes-1.0.0.jar`

### What the build script does

1. Extracts Forge/ASM/MC jars from the modpack zip as a compile-time classpath
2. Writes minimal FML/ASM/MC stubs so the mod compiles without a full Forge dev environment
3. Compiles all sources to **Java 7 class file version 51** (required by FML's bundled ASM 4.1)
4. Packages only the mod classes -- stubs are NOT bundled (they would shadow Forge's real classes at runtime)
5. Verifies every `.class` file is version 51 before packaging

---

## Source structure

```
src/main/java/dev/vlkodlak/nargboxfixes/
├── NargboxFixes.java          Main @Mod class -- BetaCraft proxy, thread start
├── ClientEventHandler.java    Daemon thread -- BUG-1,2,5,6,7,10 fixed every 50ms
├── ChunkReloadHandler.java    BUG-10 -- G keybind, RenderGlobal#loadRenderers()
├── Reflect.java               Reflection cache and BUG-7 particle sort
└── asm/
    ├── CorePlugin.java        FMLCorePlugin entry point
    ├── Transformer.java       ASM transformer -- BUG-4, BUG-8, BUG-9
    ├── BiomeBlend.java        BUG-8 biome blending helper (3x3 neighbourhood vote)
    └── OcclusionState.java    BUG-9 nametag ray-cast occlusion state
```

---

## Design notes

**Why a daemon thread instead of TickRegistry / @ForgeSubscribe?**

- `TickRegistry` was removed from this FML build (4.7.35.556)
- `@ForgeSubscribe` triggers EventBus to reflect on all declared methods at registration time. If any method signature contains an obfuscated MC class (e.g. `EntityClientPlayerMP`, `WorldEvent.Load`), the JVM tries to load it -- and crashes because the class names are obfuscated in this modpack's `minecraft.jar`
- A plain daemon thread polling every 50 ms has no such restrictions and works on any FML version

**Why Java 7 class files?**

FML's bundled ASM 4.1 throws `IllegalArgumentException` when it encounters Java 8 class file version 52. All files in this mod compile to version 51 (Java 7) to pass FML's class scanner.

**Why no direct MC class imports?**

EventBus and FML's bootstrap scanner reflect on class members at load time. Any field, method parameter, or return type referencing an obfuscated MC class causes a `NoClassDefFoundError`. All MC access goes through `java.lang.reflect` at runtime only.

---

## Related

- [vlkodlaks-server-loader](https://github.com/Vlkodlak148/vlkodlaks-server-loader) -- server-side launcher for the same modpack

---

## License

GNU General Public License v3.0 -- see [LICENSE](LICENSE) for details.
