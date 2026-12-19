package github.formlessdragon.appcompat.asm;

import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyPatcher;
import net.minecraft.launchwrapper.IClassTransformer;
import org.jetbrains.annotations.Nullable;

/**
 * O(1)-dispatched ASM transformer applying dual-side-safe dedicated-server guards to third-party
 * mod classes (item:152):
 * <ul>
 *     <li>GregTech #2901 ({@code MultiblockBuilderBehavior}, {@code PatternStringError},
 *     {@code MetaTileEntity#getPickItem})</li>
 *     <li>EnderUtilities 0.7.15 ({@code ItemBuildersWand$Mode}, {@code ItemPetContract},
 *     {@code ItemLivingManipulator})</li>
 *     <li>BetterQuesting Unofficial 4.3.2 ({@code QuestTranslation}, {@code AdvancementDump},
 *     {@code BQ_CommandDebug})</li>
 *     <li>ModularUI 3.1.6 ({@code TileEntityGuiFactory#verifyTile}, {@code SClipboard#copyToClipboard})</li>
 *     <li>GTLiteCore 1.0.0 ({@code DelegatorInfoProvider#addProbeInfo})</li>
 *     <li>TheOneProbe 1.4.28 ({@code DefaultProbeInfoProvider#showMobSpawnerInfo})</li>
 *     <li>ae2gtaddon 1.1.0 ({@code MixinConfigPlugin#shouldApplyMixin} server guard for
 *     {@code MixinEncodingModePanel})</li>
 * </ul>
 * <p>
 * Contains zero hard references to optional mods or client-only classes and is an immediate O(1)
 * no-op for every other class or when any optional mod is absent.
 */
public final class ServerSideSafetyTransformer implements IClassTransformer {

    static final String SELF_PACKAGE_PREFIX = "github.formlessdragon.appcompat.";

    @Override
    public byte[] transform(@Nullable final String name,
                            @Nullable final String transformedName,
                            @Nullable final byte[] basicClass) {
        final String className = transformedName != null ? transformedName : name;
        if (className == null || className.startsWith(SELF_PACKAGE_PREFIX)) {
            return basicClass;
        }
        if (!ServerSideSafetyPatcher.isTargetClass(className)) {
            return basicClass;
        }
        return ServerSideSafetyPatcher.patchClassBytes(className, basicClass);
    }
}
