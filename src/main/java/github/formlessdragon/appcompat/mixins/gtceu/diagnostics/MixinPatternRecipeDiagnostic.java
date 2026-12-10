package github.formlessdragon.appcompat.mixins.gtceu.diagnostics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics;
@Mixin(targets="gregtech.api.recipes.Recipe",remap=false,priority=900)
public abstract class MixinPatternRecipeDiagnostic {
 @Inject(method="matches(ZLnet/minecraftforge/items/IItemHandlerModifiable;Lgregtech/api/capability/IMultipleTankHandler;)Z",at=@At("RETURN"),require=1)
 private void appcompat$match(boolean consume,net.minecraftforge.items.IItemHandlerModifiable items,gregtech.api.capability.IMultipleTankHandler fluids,CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result(consume?"consuming-input-match":"simulated-input-match",ci.getReturnValue());}
}
