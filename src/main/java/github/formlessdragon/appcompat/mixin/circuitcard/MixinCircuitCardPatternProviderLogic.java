package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.config.Actionable;
import ae2.api.config.PatternProviderInsertionMode;
import ae2.api.crafting.IPatternDetails;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.upgrades.IUpgradeInventory;
import ae2.helpers.patternprovider.PatternProviderLogic;
import ae2.helpers.patternprovider.PatternProviderLogicHost;
import ae2.helpers.patternprovider.PatternProviderTarget;
import ae2.parts.p2p.PatternProviderP2PTunnelPart;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardExecutionContext;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.OptionalInt;

/**
 * Full {@code ae2gtaddon:circuit_card} support and runtime hardening on {@link PatternProviderLogic}
 * (priority 1100), operating cleanly whether or not {@code ae2gtaddon.mixins.json} was loaded by
 * the mod loader:
 * <ol>
 *     <li>Filters GregTech integrated circuits out of {@code getAvailablePatterns()} so crafting
 *     plans never report "missing Programmed Circuit".</li>
 *     <li>Redirects relocated {@code ObjectList.contains} in {@code canMergePatternPushBasic} and
 *     {@code pushPattern} so circuit-filtered patterns match stored raw patterns.</li>
 *     <li>Filters GregTech integrated circuits out of {@code patternInputs} in {@code rebuildPatterns()}
 *     when {@code ae2gtaddon:circuit_card} is installed, keeping {@code BlockingMode.YES} clean.</li>
 *     <li>Maintains a re-entrant {@link CircuitCardExecutionContext.Frame} across direct and P2P
 *     probe/push methods for BOTH circuit-configured ({@code 0..32}) and no-circuit
 *     ({@code NO_CONFIG = -1}) patterns, configuring target ghost slots strictly on real push
 *     (never on probe) with backup &amp; rollback.</li>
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

    @Shadow(remap = false)
    private ObjectList<?> pendingSendList;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$pushPatternFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$mergeProbeFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$p2pPushFrame;

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$p2pProbeFrame;

    @Unique
    private Object appcompat$activePendingSend;

    @Unique
    private EnumFacing appcompat$enqueuingPendingSendDirection;

    @Inject(method = "rebuildPatterns()V", at = @At("RETURN"), require = 1, remap = false)
    private void appcompat$filterIntegratedCircuitsFromPatternInputs(final CallbackInfo ci) {
        if (CircuitCardRuntimeGuard.hasCircuitCard(this.upgrades)) {
            CircuitCardRuntimeGuard.removeIntegratedCircuits(this.patternInputs);
        }
    }

    @Inject(
        method = "getAvailablePatterns()Ljava/util/List;",
        at = @At("RETURN"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$filterCircuitPatternsForCraftingPlan(
        final CallbackInfoReturnable<List<IPatternDetails>> cir) {
        final List<IPatternDetails> original = cir.getReturnValue();
        final List<IPatternDetails> filtered = CircuitCardRuntimeGuard.filterAvailablePatterns(this.upgrades, original);
        if (filtered != original) {
            cir.setReturnValue(filtered);
        }
    }

    @Redirect(
        method = {
            "canMergePatternPushBasic(Lae2/api/crafting/IPatternDetails;)Z",
            "pushPattern(Lae2/api/crafting/IPatternDetails;[Lae2/api/stacks/KeyCounter;I)Z"
        },
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;contains(Ljava/lang/Object;)Z"
        ),
        require = 2,
        remap = false
    )
    private boolean appcompat$containsOriginalOrFilteredPattern(final ObjectList<IPatternDetails> patterns,
                                                                final Object candidate) {
        return CircuitCardRuntimeGuard.containsPattern(patterns, candidate);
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
        this.appcompat$pushPatternFrame = appcompat$pushCircuitFrame(true, patternDetails, false);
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
        appcompat$popCircuitFrame(this.appcompat$pushPatternFrame);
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
        this.appcompat$mergeProbeFrame = appcompat$pushCircuitFrame(true, patternDetails, false);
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
        appcompat$popCircuitFrame(this.appcompat$mergeProbeFrame);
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
        this.appcompat$p2pPushFrame = appcompat$pushCircuitFrame(false, patternDetails, true);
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
        appcompat$popCircuitFrame(this.appcompat$p2pPushFrame);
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
        this.appcompat$p2pProbeFrame = appcompat$pushCircuitFrame(false, patternDetails, true);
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
        appcompat$popCircuitFrame(this.appcompat$p2pProbeFrame);
        this.appcompat$p2pProbeFrame = null;
    }

    @Inject(
        method = "collectPushTargets()Lae2/helpers/patternprovider/PatternProviderLogic$PushTargetSet;",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$wrapDirectCircuitConfiguredTargets(final CallbackInfoReturnable<Object> cir) {
        if (!CircuitCardExecutionContext.isCircuitControlActive()) {
            return;
        }
        CircuitCardRuntimeGuard.wrapConfiguredPushTargetSet(
            cir.getReturnValue(),
            this.host != null ? this.host.getTileEntity() : null,
            CircuitCardExecutionContext.getDesiredCircuitConfig()
        );
    }

    @Inject(
        method = "addToSendList(Lae2/api/stacks/AEKey;JLnet/minecraft/util/EnumFacing;)V",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$capturePendingSendEnqueueDirection(final AEKey what,
                                                              final long amount,
                                                              final EnumFacing direction,
                                                              final CallbackInfo ci) {
        this.appcompat$enqueuingPendingSendDirection = direction;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(
        method = "addToSendList(Lae2/api/stacks/AEKey;JLnet/minecraft/util/EnumFacing;)V",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;add(Ljava/lang/Object;)Z"
        ),
        require = 1,
        remap = false
    )
    private boolean appcompat$bindPendingSendCircuitOnEnqueue(final ObjectList list,
                                                              final Object pendingSend) {
        final boolean added = list.add(pendingSend);
        if (added) {
            CircuitCardRuntimeGuard.bindPendingSendIfContextActive(
                pendingSend,
                this.appcompat$enqueuingPendingSendDirection
            );
        }
        return added;
    }

    @Inject(
        method = "addToSendList(Lae2/api/stacks/AEKey;JLnet/minecraft/util/EnumFacing;)V",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$clearPendingSendEnqueueDirection(final AEKey what,
                                                            final long amount,
                                                            final EnumFacing direction,
                                                            final CallbackInfo ci) {
        this.appcompat$enqueuingPendingSendDirection = null;
    }

    @Redirect(
        method = "sendStacksOut()Z",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;get(I)Ljava/lang/Object;"
        ),
        require = 1,
        remap = false
    )
    private Object appcompat$captureActivePendingSend(final ObjectList<?> list, final int index) {
        final Object pendingSend = list.get(index);
        this.appcompat$activePendingSend = pendingSend;
        return pendingSend;
    }

    @Redirect(
        method = "sendStacksOut()Z",
        at = @At(
            value = "INVOKE",
            target = "Lae2/helpers/patternprovider/PatternProviderTarget;insert(Lae2/api/stacks/AEKey;JLae2/api/config/Actionable;Lae2/api/config/PatternProviderInsertionMode;)J"
        ),
        require = 1,
        remap = false
    )
    private long appcompat$insertPendingSendWithCircuitGuard(final PatternProviderTarget adapter,
                                                             final AEKey what,
                                                             final long amount,
                                                             final Actionable mode,
                                                             final PatternProviderInsertionMode insertionMode) {
        return CircuitCardRuntimeGuard.insertPendingSendWithCircuitGuard(
            this.appcompat$activePendingSend,
            this.host != null ? this.host.getTileEntity() : null,
            adapter,
            what,
            amount,
            mode,
            insertionMode
        );
    }

    @Redirect(
        method = "sendStacksOut()Z",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;remove(I)Ljava/lang/Object;"
        ),
        require = 1,
        remap = false
    )
    private Object appcompat$cleanupPendingSendBindingOnDequeue(final ObjectList<?> list, final int index) {
        final Object removed = list.remove(index);
        CircuitCardRuntimeGuard.removePendingSendBinding(removed);
        if (this.appcompat$activePendingSend == removed) {
            this.appcompat$activePendingSend = null;
        }
        return removed;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(
        method = "sendStacksOut()Z",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ObjectList;set(ILjava/lang/Object;)Ljava/lang/Object;"
        ),
        require = 1,
        remap = false
    )
    private Object appcompat$transferPendingSendBindingOnPartialSend(final ObjectList list,
                                                                     final int index,
                                                                     final Object replacement) {
        final Object previous = list.set(index, replacement);
        CircuitCardRuntimeGuard.transferPendingSendBinding(previous, replacement);
        if (this.appcompat$activePendingSend == previous) {
            this.appcompat$activePendingSend = replacement;
        }
        return previous;
    }

    @Inject(method = "sendStacksOut()Z", at = @At("RETURN"), require = 1, remap = false)
    private void appcompat$clearActivePendingSendOnReturn(final CallbackInfoReturnable<Boolean> cir) {
        this.appcompat$activePendingSend = null;
    }

    @Inject(method = "clearContent()V", at = @At("HEAD"), require = 1, remap = false)
    private void appcompat$clearPendingSendBindingsOnClearContent(final CallbackInfo ci) {
        CircuitCardRuntimeGuard.clearPendingSendBindings(this.pendingSendList);
        this.appcompat$activePendingSend = null;
    }

    @Inject(method = "readFromNBT(Lnet/minecraft/nbt/NBTTagCompound;)V", at = @At("HEAD"), require = 1, remap = false)
    private void appcompat$clearPendingSendBindingsOnReadFromNbt(final NBTTagCompound tag, final CallbackInfo ci) {
        CircuitCardRuntimeGuard.clearPendingSendBindings(this.pendingSendList);
        this.appcompat$activePendingSend = null;
    }

    @Unique
    private CircuitCardExecutionContext.Frame appcompat$pushCircuitFrame(final boolean topLevel,
                                                                         final IPatternDetails patternDetails,
                                                                         final boolean fromP2p) {
        final boolean hasCard = CircuitCardRuntimeGuard.hasCircuitCard(this.upgrades);
        if (!hasCard) {
            CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL);
            return CircuitCardExecutionContext.push(
                topLevel, false, CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL, fromP2p
            );
        }
        final OptionalInt circuit = CircuitCardRuntimeGuard.findPatternCircuitConfiguration(patternDetails);
        final int desired = circuit.isPresent() ? circuit.getAsInt() : CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL;
        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(desired);
        return CircuitCardExecutionContext.push(topLevel, true, desired, fromP2p);
    }

    @Unique
    private void appcompat$popCircuitFrame(final CircuitCardExecutionContext.Frame frame) {
        CircuitCardExecutionContext.pop(frame);
        final int restored = CircuitCardExecutionContext.isCircuitControlActive()
            ? CircuitCardExecutionContext.getDesiredCircuitConfig()
            : CircuitCardRuntimeGuard.NO_CIRCUIT_SENTINEL;
        CircuitCardRuntimeGuard.syncAe2GtAddonActiveCircuit(restored);
    }
}
