package github.formlessdragon.appcompat;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.jetbrains.annotations.Nullable;
import zone.rong.mixinbooter.IEarlyMixinLoader;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Coremod entry point. On Forge 1.12 mixins arrive through MixinBooter: this plugin is the early
 * loader (config is registered before mod construction), see AppCompatLateMixinLoader for the
 * late pass.
 */
public class AppCompatLoadingPlugin implements IFMLLoadingPlugin, IEarlyMixinLoader {

    static final String MIXIN_CONFIG = "appcompat.mixin.json";
    /** GT classes are already loaded by the time the early pass runs, so those mixins go late. */
    static final String GTCEU_MIXIN_CONFIG = "appcompat.gtceu.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return Collections.singletonList(MIXIN_CONFIG);
    }

    @Override
    public @Nullable String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public @Nullable String getModContainerClass() {
        return null;
    }

    @Override
    public @Nullable String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> map) {
    }

    @Override
    public @Nullable String getAccessTransformerClass() {
        return null;
    }
}