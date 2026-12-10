package github.formlessdragon.appcompat;
import zone.rong.mixinbooter.ILateMixinLoader;
import zone.rong.mixinbooter.MixinLoader;
import java.util.List;
/** Only the quantity wrapper is targeted; GT coremod-loaded Mods is excluded. */
@MixinLoader
public class AppCompatLateMixinLoader implements ILateMixinLoader {
 @Override public List<String> getMixinConfigs() { return List.of("appcompat.quantity.mixin.json"); }
}
