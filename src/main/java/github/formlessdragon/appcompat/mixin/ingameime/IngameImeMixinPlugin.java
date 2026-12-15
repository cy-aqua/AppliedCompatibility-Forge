package github.formlessdragon.appcompat.mixin.ingameime;

import github.formlessdragon.appcompat.bridge.ingameime.IngameImeMixinGate;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Optional {@link IMixinConfigPlugin} for {@code appcompat.ingameime.mixin.json}.
 * <p>
 * Double-checks the client-side and {@code ingameime} presence gate on every query. It never
 * references IngameIME or SDL classes.
 */
public class IngameImeMixinPlugin implements IMixinConfigPlugin {

    // Keep the original stack signature, including optional callback interfaces, without
    // linking those types into AppCompat or changing any JNI registration names.
    private static final Handle BOOTSTRAP = new Handle(Opcodes.H_INVOKESTATIC,
        "github/formlessdragon/appcompat/bridge/ingameime/ImeThreadBridge", "bootstrap",
        "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)"
            + "Ljava/lang/invoke/CallSite;", false);

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return IngameImeMixinGate.shouldApplyMixin();
    }

    @Override
    public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(final String targetClassName, final ClassNode targetClass,
                         final String mixinClassName, final IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(final String targetClassName, final ClassNode targetClass,
                          final String mixinClassName, final IMixinInfo mixinInfo) {
        final boolean rust = "com.dhj.ingameime.rust.RustImeLibrary".equals(targetClassName);
        if (!rust && !"com.dhj.ingameime.Internal".equals(targetClassName)) {
            return;
        }
        for (final MethodNode method : targetClass.methods) {
            for (final AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode call) || call.getOpcode() != Opcodes.INVOKESTATIC
                    || !targetClass.name.equals(call.owner)) {
                    continue;
                }
                if (rust ? call.name.startsWith("rust_ime_library_") : isUiCallback(call.name)) {
                    method.instructions.set(call, new InvokeDynamicInsnNode(call.name, call.desc, BOOTSTRAP));
                }
            }
        }
    }

    private static boolean isUiCallback(final String name) {
        return switch (name) {
            case "handlePreEditCallback", "handleCommitCallback",
                 "handleCandidateListCallback", "handleInputModeCallback" -> true;
            default -> false;
        };
    }
}
