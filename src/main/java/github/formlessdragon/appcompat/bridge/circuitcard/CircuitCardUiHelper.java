package github.formlessdragon.appcompat.bridge.circuitcard;

import ae2.client.gui.Icon;
import ae2.client.gui.widgets.ToggleButton;
import github.formlessdragon.appcompat.AppliedCompatibility;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Aligns {@code ae2gtaddon}'s HEI circuit toggle button with Supergiant's green/red merge toggle
 * icons ({@link Icon#S_MERGE_ENABLED} / {@link Icon#S_MERGE_DISABLED}), localized tooltips, and
 * persisted client preference.
 * <p>
 * Semantic mapping (preserving {@code ae2gtaddon}'s underlying {@code ignoreCircuit} boolean):
 * <ul>
 *     <li>{@code ignoreCircuit == false} (state OFF on the button) -> GREEN ({@link Icon#S_MERGE_ENABLED}),
 *     tooltip: "写入编程电路" / "Write Programmed Circuit".</li>
 *     <li>{@code ignoreCircuit == true} (state ON on the button) -> RED ({@link Icon#S_MERGE_DISABLED}),
 *     tooltip: "不写入编程电路" / "Do Not Write Programmed Circuit".</li>
 * </ul>
 */
public final class CircuitCardUiHelper {

    public static final String KEY_WRITE_ENABLED = "gui.tooltips.appcompat.WriteCircuitEnabled";
    public static final String KEY_WRITE_ENABLED_DESC = "gui.tooltips.appcompat.WriteCircuitEnabledDesc";
    public static final String KEY_WRITE_DISABLED = "gui.tooltips.appcompat.WriteCircuitDisabled";
    public static final String KEY_WRITE_DISABLED_DESC = "gui.tooltips.appcompat.WriteCircuitDisabledDesc";

    private static volatile boolean toggleFieldsResolved;
    private static volatile Field iconOnField;
    private static volatile Field iconOffField;
    private static volatile Field listenerField;

    private CircuitCardUiHelper() {
    }

    /**
     * Restyles the given {@code ignoreCircuitButton} and wraps its listener to persist every toggle.
     */
    public static void restyleAndBindCircuitToggleButton(@Nullable final ToggleButton button) {
        if (button == null) {
            return;
        }
        ensureToggleFields();
        try {
            if (iconOffField != null && iconOnField != null) {
                // state == false means ignoreCircuit == false (Write Programmed Circuit -> GREEN)
                iconOffField.set(button, Icon.S_MERGE_ENABLED);
                // state == true means ignoreCircuit == true (Do Not Write Programmed Circuit -> RED)
                iconOnField.set(button, Icon.S_MERGE_DISABLED);
            }
            if (listenerField != null) {
                final Object current = listenerField.get(button);
                if (current instanceof ToggleButton.Listener original
                    && !(current instanceof PersistingCircuitToggleListener)) {
                    listenerField.set(button, new PersistingCircuitToggleListener(original));
                }
            }
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed to restyle ae2gtaddon circuit toggle button", t);
        }

        final List<ITextComponent> writeTooltip = Arrays.asList(
            new TextComponentTranslation(KEY_WRITE_ENABLED),
            new TextComponentTranslation(KEY_WRITE_ENABLED_DESC)
        );
        final List<ITextComponent> skipTooltip = Arrays.asList(
            new TextComponentTranslation(KEY_WRITE_DISABLED),
            new TextComponentTranslation(KEY_WRITE_DISABLED_DESC)
        );
        // state == false -> writeTooltip (green); state == true -> skipTooltip (red)
        button.setTooltipOff(writeTooltip);
        button.setTooltipOn(skipTooltip);
        button.setState(CircuitEncodingPreferenceStore.isIgnoreCircuit());
    }

    /**
     * Applies the persisted circuit toggle state to {@code ProcessingEncodingPanel}'s mixed-in
     * {@code ae2gtaddon$ignoreCircuitButton} and {@code ae2gtaddon$importMode}.
     *
     * @return {@code true} if {@code ae2gtaddon}'s own button was found and restyled;
     * {@code false} if {@code ae2gtaddon.mixins.json} did not apply (so AC should mount its own
     * fallback toggle button on {@code ProcessingEncodingPanel}).
     */
    public static boolean initNormalProcessingPanel(final Object panel) {
        if (panel == null) {
            return false;
        }
        final boolean ignoreCircuit = CircuitEncodingPreferenceStore.isIgnoreCircuit();
        final Object importMode = readField(panel, "ae2gtaddon$importMode");
        if (importMode != null) {
            invokeBooleanSetter(importMode, "ae2gtaddon$setIgnoreCircuit", ignoreCircuit);
        }
        final Object buttonObj = readField(panel, "ae2gtaddon$ignoreCircuitButton");
        if (buttonObj instanceof ToggleButton button) {
            restyleAndBindCircuitToggleButton(button);
            return true;
        }
        return false;
    }

    /**
     * Creates a standalone green/red circuit toggle button for standard
     * {@code ProcessingEncodingPanel} when {@code ae2gtaddon.mixins.json} was not loaded.
     */
    public static ToggleButton createFallbackCircuitToggleButton() {
        final ToggleButton button = new ToggleButton(
            Icon.S_MERGE_DISABLED,
            Icon.S_MERGE_ENABLED,
            CircuitEncodingPreferenceStore::setIgnoreCircuit
        );
        button.setHalfSize(true);
        button.setDisableBackground(true);
        restyleAndBindCircuitToggleButton(button);
        return button;
    }

    /**
     * Applies the persisted circuit toggle state to {@code ExtendedProcessingEncodingPanel}'s
     * {@code ignoreCircuitButton} and {@code container}.
     */
    public static void initExtendedProcessingPanel(final Object panel, @Nullable final ToggleButton button) {
        if (panel == null) {
            return;
        }
        final boolean ignoreCircuit = CircuitEncodingPreferenceStore.isIgnoreCircuit();
        final Object container = readField(panel, "container");
        if (container != null) {
            invokeBooleanSetter(container, "setIgnoreCircuit", ignoreCircuit);
        }
        if (button != null) {
            restyleAndBindCircuitToggleButton(button);
        }
    }

    private static void ensureToggleFields() {
        if (toggleFieldsResolved) {
            return;
        }
        synchronized (CircuitCardUiHelper.class) {
            if (toggleFieldsResolved) {
                return;
            }
            try {
                final Field onF = ToggleButton.class.getDeclaredField("iconOn");
                onF.setAccessible(true);
                final Field offF = ToggleButton.class.getDeclaredField("iconOff");
                offF.setAccessible(true);
                final Field lstF = ToggleButton.class.getDeclaredField("listener");
                lstF.setAccessible(true);
                iconOnField = onF;
                iconOffField = offF;
                listenerField = lstF;
            } catch (final Throwable t) {
                AppliedCompatibility.LOGGER.warn("Unable to resolve ToggleButton fields for circuit toggle", t);
            } finally {
                toggleFieldsResolved = true;
            }
        }
    }

    @Nullable
    private static Object readField(final Object instance, final String fieldName) {
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class) {
            try {
                final Field f = current.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(instance);
            } catch (final NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (final Throwable t) {
                AppliedCompatibility.LOGGER.warn("Failed reading field {} on {}", fieldName, current.getName(), t);
                return null;
            }
        }
        return null;
    }

    private static void invokeBooleanSetter(final Object target, final String methodName, final boolean value) {
        try {
            final Method m = target.getClass().getMethod(methodName, boolean.class);
            m.invoke(target, value);
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed invoking {} on {}", methodName, target.getClass().getName(), t);
        }
    }

    private static final class PersistingCircuitToggleListener implements ToggleButton.Listener {
        private final ToggleButton.Listener delegate;

        private PersistingCircuitToggleListener(final ToggleButton.Listener delegate) {
            this.delegate = delegate;
        }

        @Override
        public void onChange(final boolean newIgnoreCircuitState) {
            CircuitEncodingPreferenceStore.setIgnoreCircuit(newIgnoreCircuitState);
            this.delegate.onChange(newIgnoreCircuitState);
        }
    }
}
