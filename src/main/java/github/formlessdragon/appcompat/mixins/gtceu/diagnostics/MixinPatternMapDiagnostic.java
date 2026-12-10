package github.formlessdragon.appcompat.mixins.gtceu.diagnostics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics;
import java.util.List;
import gregtech.api.recipes.Recipe;
@Mixin(targets="gregtech.api.recipes.RecipeMap",remap=false, priority=900)
public abstract class MixinPatternMapDiagnostic {
 @Inject(method="findRecipe(JLjava/util/List;Ljava/util/List;)Lgregtech/api/recipes/Recipe;",at=@At("RETURN"),require=1)
 private void appcompat$lookup(long voltage,List<?> items,List<?> fluids,CallbackInfoReturnable<Recipe> ci){PatternDiagnostics.mapResult(this,ci.getReturnValue(),voltage,items.size(),fluids.size());}
}
