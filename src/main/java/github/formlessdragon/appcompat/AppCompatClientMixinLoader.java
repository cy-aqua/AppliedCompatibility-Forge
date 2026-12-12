package github.formlessdragon.appcompat;

import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Client-only patches that retarget gtlitecore's GUI textures.
 * <p>
 * Kept apart from the shared late loader so the server and the other modules are untouched; the
 * config itself only lists client mixins, so a dedicated server queue would simply apply nothing.
 */
public class AppCompatClientMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of("appcompat.client.mixin.json");
    }
}
