package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.asm.RenderLibKeyboardCompat;
import github.formlessdragon.appcompat.asm.YmAdditionsBootstrapCompat;
import net.minecraftforge.fml.relauncher.FMLLaunchHandler;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import net.minecraftforge.fml.relauncher.Side;
import org.jetbrains.annotations.Nullable;
import zone.rong.mixinbooter.IEarlyMixinLoader;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Coremod entry point. On Forge 1.12 mixins arrive through MixinBooter: this plugin is the early
 * loader (config is registered before mod construction), see AppCompatLateMixinLoader for the
 * late pass.
 */
@IFMLLoadingPlugin.TransformerExclusions({
    "github.formlessdragon.appcompat.asm.",
    "github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyPatcher",
    "github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyGate"
})
public class AppCompatLoadingPlugin implements IFMLLoadingPlugin, IEarlyMixinLoader {

    static final String MIXIN_CONFIG = "appcompat.mixin.json";
    /** GT classes are already loaded by the time the early pass runs, so those mixins go late. */
    static final String GTCEU_MIXIN_CONFIG = "appcompat.gtceu.mixin.json";
    static final String YMA_CLASS_VERSION_TRANSFORMER =
        "github.formlessdragon.appcompat.asm.YmAdditionsClassVersionTransformer";
    static final String OBJECT_HOLDER_ANNOTATION_TRANSFORMER =
        "github.formlessdragon.appcompat.asm.ObjectHolderAnnotationTransformer";
    static final String LEGACY_TINY_TNT_TRANSFORMER =
        "github.formlessdragon.appcompat.asm.LegacyTinyTntTransformer";
    static final String SERVER_SIDE_SAFETY_TRANSFORMER =
        "github.formlessdragon.appcompat.asm.ServerSideSafetyTransformer";

    @Override
    public List<String> getMixinConfigs() {
        return Collections.singletonList(MIXIN_CONFIG);
    }

    @Override
    public @Nullable String[] getASMTransformerClass() {
        return new String[] {
            YMA_CLASS_VERSION_TRANSFORMER,
            OBJECT_HOLDER_ANNOTATION_TRANSFORMER,
            LEGACY_TINY_TNT_TRANSFORMER,
            SERVER_SIDE_SAFETY_TRANSFORMER
        };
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
        RenderLibKeyboardCompat.install(FMLLaunchHandler.side() == Side.CLIENT, getClass().getClassLoader());
        final Object locObj = map != null ? map.get("mcLocation") : null;
        final File mcLocation = locObj instanceof File f ? f : null;
        YmAdditionsBootstrapCompat.unignoreYmAdditionsModFiles(mcLocation);
    }

    @Override
    public @Nullable String getAccessTransformerClass() {
        return null;
    }
}