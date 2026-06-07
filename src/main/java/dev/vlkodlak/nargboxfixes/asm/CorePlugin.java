package dev.vlkodlak.nargboxfixes.asm;

import cpw.mods.fml.relauncher.IFMLLoadingPlugin;
import java.util.Map;

/**
 * FML coremod entry point. Registered via META-INF/MANIFEST.MF.
 * Must be in coremods/ (not mods/) for FML to read the manifest.
 */
public class CorePlugin implements IFMLLoadingPlugin {

    @Override
    public String[] getASMTransformerClass() {
        return new String[]{ "dev.vlkodlak.nargboxfixes.asm.Transformer" };
    }

    @Override public String getModContainerClass()      { return null; }
    @Override public String getSetupClass()             { return null; }
    @Override public String[] getLibraryRequestClass() { return null; }
    @Override public void injectData(Map<String, Object> data) {}
}
