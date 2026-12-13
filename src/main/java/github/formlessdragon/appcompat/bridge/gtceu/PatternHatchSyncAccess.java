package github.formlessdragon.appcompat.bridge.gtceu;

import org.jetbrains.annotations.Nullable;

/**
 * Bridge contract implemented via Mixin on {@code PartMachineMECraftingPatternInputHatch} so
 * {@link GtceuPatternHatchContainer} can observe out-of-band pattern inventory changes in O(1)
 * and push live custom-name updates to tracking clients.
 */
public interface PatternHatchSyncAccess {

    /**
     * Monotonically increasing revision bumped whenever {@code onPatternChange} runs on the hatch
     * (including direct MUI2 GUI edits, NBT loads, and data-stick config pastes).
     */
    long appcompat$getPatternInventoryVersion();

    /**
     * Sends the current custom name to tracking clients immediately via GTCEu custom tile data.
     */
    void appcompat$syncCustomNameNow(@Nullable String customName);
}
