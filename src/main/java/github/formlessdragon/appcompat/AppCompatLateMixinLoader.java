package github.formlessdragon.appcompat;
import zone.rong.mixinbooter.ILateMixinLoader;
import zone.rong.mixinbooter.MixinLoader;
import java.util.List;
/** Independent late fixes; GT coremod-loaded Mods and holder are excluded. */
@MixinLoader
public class AppCompatLateMixinLoader implements ILateMixinLoader {
 @Override public List<String> getMixinConfigs() { return List.of("appcompat.quantity.mixin.json", "appcompat.stocking.mixin.json", "appcompat.pattern-diagnostics.mixin.json"); }
 @Override public boolean shouldMixinConfigQueue(String name) { return !name.equals("appcompat.pattern-diagnostics.mixin.json") || github.formlessdragon.appcompat.bridge.gtceu.PatternDiagnostics.enabled(); }
}
