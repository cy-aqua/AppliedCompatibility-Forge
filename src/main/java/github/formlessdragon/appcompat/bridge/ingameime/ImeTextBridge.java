package github.formlessdragon.appcompat.bridge.ingameime;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Keep screen and widget key handlers in the commit path, including AE2's search responder. */
public final class ImeTextBridge {
    private ImeTextBridge() {
    }

    public static CallSite bootstrap(final MethodHandles.Lookup caller, final String name,
                                     final MethodType type) throws ReflectiveOperationException {
        final MethodHandle original = caller.findVirtual(type.parameterType(0), name, type.dropParameterTypes(0, 1));
        final StringBuilder buffer;
        try {
            final Class<?> handler = Class.forName("me.eigenraven.lwjgl3ify.client.TextFieldHandler",
                false, caller.lookupClass().getClassLoader());
            buffer = (StringBuilder) handler.getField("textBuffer").get(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return new ConstantCallSite(original);
        }
        if (buffer == null) {
            return new ConstantCallSite(original);
        }
        final MethodType generic = type.changeParameterType(0, Object.class);
        final MethodHandle scoped = MethodHandles.lookup().findStatic(ImeTextBridge.class, "keyTyped",
            generic.insertParameterTypes(0, MethodHandle.class, StringBuilder.class));
        return new ConstantCallSite(scoped.bindTo(original.asType(generic)).bindTo(buffer).asType(type));
    }

    // GameFixerUpper consumes the SDL buffer instead of the argument to GuiTextField.writeText.
    // An IME commit has no corresponding SDL TextEvent. Preserve any unrelated pending input.
    private static void keyTyped(final MethodHandle original, final StringBuilder buffer,
                                 final Object screen, final char character, final int key) throws Throwable {
        final String pending = buffer.toString();
        try {
            buffer.setLength(0);
            buffer.append(character);
            original.invokeExact(screen, character, key);
        } finally {
            buffer.setLength(0);
            buffer.append(pending);
        }
    }
}
