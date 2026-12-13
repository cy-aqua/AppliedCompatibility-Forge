package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.crafting.IPatternDetails;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.upgrades.IUpgradeInventory;
import ae2.helpers.patternprovider.PatternProviderLogic;
import ae2.helpers.patternprovider.PatternProviderLogicHost;
import ae2.parts.p2p.PatternProviderP2PTunnelPart;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardExecutionContext;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hardens {@link PatternProviderLogic} alongside {@code ae2gtaddon} (priority 1100, zero redirect
 * conflicts):
 * <ol>
 *     <li>Filters GregTech integrated circuits out of {@code patternInputs} in {@code rebuildPatterns()}
 *     when {@code ae2gtaddon:circuit_card} is installed, keeping {@code BlockingMode.YES} clean.</li>
 *     <li>Maintains a re-entrant {@link CircuitCardExecutionContext.Frame} across direct and P2P
 *     probe/push methods so patterns <em>without</em> a programmed circuit reset target ghost slots
 *     to {@code NO_CONFIG (-1)} on real push (never on probe) and isolate many-to-many P2P providers.</li>
 *     <li>Wraps direct targets returned by {@code collectPushTargets()} with no-circuit reset
 *     wrappers when a no-circuit pattern is being pushed from a circuit-card-equipped provider.</li>
 * </ol>
 */
@Mixin(value = PatternProviderLogic.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardPatternProviderLogic {

    @Shadow(remap = false)
    private IUpgradeInventory upgrades;

    @Shadow(remap = false)
    private PatternProviderLogicHost host;

    @Shadow(remap = false)
    private ObjectSet<AEKey> patternInputs;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$pushPatternFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$mergeProbeFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$p2pPushFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$p2pProbeFrame;

    @Inject(method = "rebuildPatterns()V", at = @At("RETURN"), require = 1, remap = false)
    private void appcompat$filterIntegratedCircuitsFromPatternInputs(final CallbackInfo ci) {
        if (CircuitCardRuntimeGuard.hasCircuitCard(this.upgrades)) {
            CircuitCardRuntimeGuard.removeIntegratedCircuits(this.patternInputs);
        }
    }

    @Inject(
        method = "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)Z",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginPushPatternContext(final IPatternDetails patternDetails,
                                                   final KeyCounter[] inputHolder,
                                                   final int multiplier,
                                                   final CallbackInfoReturnable<Boolean> cir) {
        this.appcompat$pushPatternFrame = CircuitCardExecutionContext.push(
            true, appcompat$shouldResetToNoCircuit(patternDetails)
        );
    }

    @Inject(
        method = "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)Z",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endPushPatternContext(final IPatternDetails patternDetails,
                                                 final KeyCounter[] inputHolder,
                                                 final int multiplier,
                                                 final CallbackInfoReturnable<Boolean> cir) {
        CircuitCardExecutionContext.pop(this.appcompat$pushPatternFrame);
        this.appcompat$pushPatternFrame = null;
    }

    @Inject(
        method = "getMaxPatternPushMultiplier(Lae2/api/crafting/IPatternDetails;I)I",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginMergeProbeContext(final IPatternDetails patternDetails,
                                                  final int maxMultiplier,
                                                  final CallbackInfoReturnable<Integer> cir) {
        this.appcompat$mergeProbeFrame = CircuitCardExecutionContext.push(
            true, appcompat$shouldResetToNoCircuit(patternDetails)
        );
    }

    @Inject(
        method = "getMaxPatternPushMultiplier(Lae2/api/crafting/IPatternDetails;I)I",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endMergeProbeContext(final IPatternDetails patternDetails,
                                                final int maxMultiplier,
                                                final CallbackInfoReturnable<Integer> cir) {
        CircuitCardExecutionContext.pop(this.appcompat$mergeProbeFrame);
        this.appcompat$mergeProbeFrame = null;
    }

    @Inject(
        method = "pushPatternThroughP2P(Lae2/parts/p2p/PatternProviderP2PTunnelPart;Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)Z",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginP2pPushContext(final PatternProviderP2PTunnelPart inputTunnel,
                                               final IPatternDetails patternDetails,
                                               final KeyCounter[] inputHolder,
                                               final int multiplier,
                                               final CallbackInfoReturnable<Boolean> cir) {
        this.appcompat$p2pPushFrame = CircuitCardExecutionContext.push(
            false, appcompat$shouldResetToNoCircuit(patternDetails)
        );
    }

    @Inject(
        method = "pushPatternThroughP2P(Lae2/parts/p2p/PatternProviderP2PTunnelPart;Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)Z",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endP2pPushContext(final PatternProviderP2PTunnelPart inputTunnel,
                                             final IPatternDetails patternDetails,
                                             final KeyCounter[] inputHolder,
                                             final int multiplier,
                                             final CallbackInfoReturnable<Boolean> cir) {
        CircuitCardExecutionContext.pop(this.appcompat$p2pPushFrame);
        this.appcompat$p2pPushFrame = null;
    }

    @Inject(
        method = "getMaxPatternPushMultiplierThroughP2P(Lae2/parts/p2p/PatternProviderP2PTunnelPart;Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)I",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginP2pProbeContext(final PatternProviderP2PTunnelPart inputTunnel,
                                                final IPatternDetails patternDetails,
                                                final KeyCounter[] inputs,
                                                final int maxMultiplier,
                                                final CallbackInfoReturnable<Integer> cir) {
        this.appcompat$p2pProbeFrame = CircuitCardExecutionContext.push(
            false, appcompat$shouldResetToNoCircuit(patternDetails)
        );
    }

    @Inject(
        method = "getMaxPatternPushMultiplierThroughP2P(Lae2/parts/p2p/PatternProviderP2PTunnelPart;Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)I",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endP2pProbeContext(final PatternProviderP2PTunnelPart inputTunnel,
                                              final IPatternDetails patternDetails,
                                              final KeyCounter[] inputs,
                                              final int maxMultiplier,
                                              final CallbackInfoReturnable<Integer> cir) {
        CircuitCardExecutionContext.pop(this.appcompat$p2pProbeFrame);
        this.appcompat$p2pProbeFrame = null;
    }

    @Inject(
        method = "collectPushTargets()Lae2/helpers/patternprovider/PatternProviderLogic$PushTargetSet;",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$wrapDirectNoCircuitResetTargets(final CallbackInfoReturnable<Object> cir) {
        if (!CircuitCardExecutionContext.isResetToNoCircuitActive()) {
            return;
        }
        CircuitCardRuntimeGuard.wrapNoCircuitResetPushTargetSet(
            cir.getReturnValue(), this.host != null ? this.host.getTileEntity() : null
        );
    }

    @Unique
    private boolean appcompat$shouldResetToNoCircuit(final IPatternDetails patternDetails) {
        if (!CircuitCardRuntimeGuard.hasCircuitCard(this.upgrades)) {
            return false;
        }
        return CircuitCardRuntimeGuard.findPatternCircuitConfiguration(patternDetails).isEmpty();
    }
}
