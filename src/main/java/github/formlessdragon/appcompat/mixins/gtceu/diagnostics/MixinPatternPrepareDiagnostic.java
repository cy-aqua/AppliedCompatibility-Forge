package github.formlessdragon.appcompat.mixins.gtceu.diagnostics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics;
import gregtech.api.recipes.Recipe;
import gregtech.api.capability.IMultipleTankHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
@Mixin(targets="gregtech.api.capability.impl.AbstractRecipeLogic", remap=false, priority=900)
public abstract class MixinPatternPrepareDiagnostic {
 @Inject(method="setupAndConsumeRecipeInputs(Lgregtech/api/recipes/Recipe;Lnet/minecraftforge/items/IItemHandlerModifiable;Lgregtech/api/capability/IMultipleTankHandler;)Lgregtech/api/recipes/Recipe;",at=@At("HEAD"),require=1)
 private void appcompat$prepare(Recipe recipe,IItemHandlerModifiable items,IMultipleTankHandler fluids,CallbackInfoReturnable<Recipe> ci){PatternDiagnostics.beginPrepare(this);}
 @Inject(method="setupAndConsumeRecipeInputs(Lgregtech/api/recipes/Recipe;Lnet/minecraftforge/items/IItemHandlerModifiable;Lgregtech/api/capability/IMultipleTankHandler;)Lgregtech/api/recipes/Recipe;",at=@At("RETURN"),require=1)
 private void appcompat$prepared(Recipe recipe,IItemHandlerModifiable items,IMultipleTankHandler fluids,CallbackInfoReturnable<Recipe> ci){PatternDiagnostics.result("prepare",ci.getReturnValue()!=null);}
 @Inject(method="hasEnoughPower(JI)Z",at=@At("RETURN"),require=1) private void appcompat$power(long eut,int ticks,CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("power",ci.getReturnValue());}
 @Inject(method="checkOutputSpaceItems(Lgregtech/api/recipes/Recipe;Lnet/minecraftforge/items/IItemHandlerModifiable;)Z",at=@At("RETURN"),require=1) private void appcompat$items(Recipe recipe,IItemHandlerModifiable items,CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("item-output",ci.getReturnValue());}
 @Inject(method="checkOutputSpaceFluids(Lgregtech/api/recipes/Recipe;Lgregtech/api/capability/IMultipleTankHandler;)Z",at=@At("RETURN"),require=1) private void appcompat$fluids(Recipe recipe,IMultipleTankHandler fluids,CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("fluid-output",ci.getReturnValue());}
 @Inject(method="shouldSearchForRecipes()Z",at=@At("HEAD"),require=1) private void appcompat$gateStart(CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.beginSearch(this);}
 @Inject(method="shouldSearchForRecipes()Z",at=@At("RETURN"),require=1) private void appcompat$gateEnd(CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("search-gate",ci.getReturnValue());if(!ci.getReturnValue())PatternDiagnostics.endSearch(this);}
 @Inject(method="canFitNewOutputs()Z",at=@At("RETURN"),require=1) private void appcompat$outputGate(CallbackInfoReturnable<Boolean> ci){PatternDiagnostics.result("output-gate",ci.getReturnValue());}
 @Inject(method="subTickOC(Lgregtech/api/recipes/logic/OCResult;Lgregtech/api/recipes/Recipe;Lnet/minecraftforge/items/IItemHandlerModifiable;Lgregtech/api/capability/IMultipleTankHandler;)Lgregtech/api/recipes/Recipe;",at=@At("RETURN"),require=1)
 private void appcompat$subtick(gregtech.api.recipes.logic.OCResult oc,Recipe recipe,IItemHandlerModifiable items,IMultipleTankHandler fluids,CallbackInfoReturnable<Recipe> ci){PatternDiagnostics.result("subtick-capacity",ci.getReturnValue()!=null);}
 @Inject(method="setupRecipe(Lgregtech/api/recipes/Recipe;)V",at=@At("RETURN"),require=1) private void appcompat$started(Recipe recipe,CallbackInfo ci){PatternDiagnostics.result("setup-started",true);PatternDiagnostics.endSearch(this);}
}


