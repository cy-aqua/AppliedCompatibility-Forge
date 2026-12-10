package github.formlessdragon.appcompat.mixins.gtceu.diagnostics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics;
@Mixin(targets="gregtech.api.capability.impl.MultiblockRecipeLogic", remap=false, priority=900)
public abstract class MixinPatternSearchDiagnostic {
 @Inject(method="trySearchNewRecipe()V",at=@At("HEAD"),require=1) private void appcompat$start(CallbackInfo ci){PatternDiagnostics.beginSearch(this);}
 @Inject(method="trySearchNewRecipe()V",at=@At("RETURN"),require=1) private void appcompat$end(CallbackInfo ci){PatternDiagnostics.endSearch(this);}
 @Inject(method="canWorkWithInputs()Z",at=@At("RETURN"),require=1) private void appcompat$inputs(CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("input-gate",ci.getReturnValue());}
 @Inject(method="checkRecipe(Lgregtech/api/recipes/Recipe;)Z",at=@At("RETURN"),require=1) private void appcompat$controller(gregtech.api.recipes.Recipe recipe,CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("controller-check",ci.getReturnValue());}
}

