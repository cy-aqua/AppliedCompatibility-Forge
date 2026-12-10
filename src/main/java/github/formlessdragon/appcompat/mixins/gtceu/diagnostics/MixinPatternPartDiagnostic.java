package github.formlessdragon.appcompat.mixins.gtceu.diagnostics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics;
@Pseudo
@Mixin(targets={"gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch","gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputMirror"},remap=false,priority=900)
public abstract class MixinPatternPartDiagnostic {
 @Inject(method="shouldUpdate()Z",at=@At("RETURN"),require=1) private void appcompat$updated(CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.partEvent(this,"should-update","returned="+ci.getReturnValue());}
 @Inject(method="inventories()Ljava/util/Iterator;",at=@At("RETURN"),require=1) private void appcompat$enumerated(CallbackInfoReturnable<java.util.Iterator<?>> ci){PatternDiagnostics.partEvent(this,"dual-enumeration","iteratorReturned="+(ci.getReturnValue()!=null));}
}
