package github.formlessdragon.appcompat.mixin.ymadditions;

import net.minecraftforge.fml.common.Loader;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Optional {@link IMixinConfigPlugin} for {@code appcompat.ymadditions.mixin.json}.
 * <p>
 * Dynamically checks whether {@code ymadditions} is loaded on every query (never caching an early
 * {@code false} before FML discovers mods), ensuring zero impact when {@code ymadditions} is absent.
 */
public class YmAdditionsMixinPlugin implements IMixinConfigPlugin {

    public static final String YMADDITIONS_MOD_ID = "ymadditions";

    private static volatile BooleanSupplier modLoadedSupplierOverride;

    public static boolean isYmAdditionsLoaded() {
        final BooleanSupplier override = modLoadedSupplierOverride;
        if (override != null) {
            return override.getAsBoolean();
        }
        try {
            return Loader.isModLoaded(YMADDITIONS_MOD_ID);
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static void setModLoadedSupplierForTesting(@Nullable final BooleanSupplier supplier) {
        modLoadedSupplierOverride = supplier;
    }

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return isYmAdditionsLoaded();
    }

    @Override
    public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(final String targetClassName, final ClassNode targetClass,
                         final String mixinClassName, final IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(final String targetClassName, final ClassNode targetClass,
                          final String mixinClassName, final IMixinInfo mixinInfo) {
    }
}
