package github.formlessdragon.appcompat;

import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.Collections;
import java.util.List;

/**
 * Late mixin pass. Nothing is registered today: the GTCEu mixins this mod used to apply target
 * {@code gregtech.api.util.Mods}, which GregTech's own coremod loads before any mixin phase, so
 * Mixin refuses them with MixinTargetAlreadyLoadedException and the client dies during mod
 * construction. The class stays so the loader hook can be reused once a non-mixin bridge exists.
 */
public class AppCompatLateMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return Collections.emptyList();
    }
}