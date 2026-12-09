package github.formlessdragon.appcompat;

import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.Collections;
import java.util.List;

/** Late mixin pass: applied once AE2's own classes exist. */
public class AppCompatLateMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return Collections.singletonList(AppCompatLoadingPlugin.GTCEU_MIXIN_CONFIG);
    }
}