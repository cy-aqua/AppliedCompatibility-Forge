package github.formlessdragon.appcompat.bridge.circuitcard;

import github.formlessdragon.appcompat.AppliedCompatibility;
import net.minecraftforge.fml.common.Loader;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Client-side persistence for the pattern encoding terminal's "Write Programmed Circuit" toggle.
 * <p>
 * Defaults to {@code writeProgrammedCircuit = true} (green button, {@code ignoreCircuit = false})
 * and persists every user toggle to {@code config/appcompat-client.properties} so reopening any
 * pattern encoding terminal or restarting Minecraft restores the last chosen state.
 */
public final class CircuitEncodingPreferenceStore {

    private static final String FILE_NAME = "appcompat-client.properties";
    private static final String KEY_WRITE_PROGRAMMED_CIRCUIT = "writeProgrammedCircuit";

    private static final Object LOCK = new Object();
    private static volatile boolean loaded;
    private static volatile boolean writeProgrammedCircuit = true;
    private static volatile Path configPathOverride;

    private CircuitEncodingPreferenceStore() {
    }

    /**
     * Returns whether programmed circuits should be written into encoded processing patterns.
     * Defaults to {@code true} (green).
     */
    public static boolean isWriteProgrammedCircuit() {
        ensureLoaded();
        return writeProgrammedCircuit;
    }

    /**
     * Returns the inverted boolean expected by {@code ae2gtaddon}'s {@code ignoreCircuit} flag
     * ({@code false} = write programmed circuit / green; {@code true} = do not write / red).
     */
    public static boolean isIgnoreCircuit() {
        return !isWriteProgrammedCircuit();
    }

    public static void setWriteProgrammedCircuit(final boolean writeCircuit) {
        synchronized (LOCK) {
            ensureLoadedLocked();
            writeProgrammedCircuit = writeCircuit;
            saveLocked();
        }
    }

    public static void setIgnoreCircuit(final boolean ignoreCircuit) {
        setWriteProgrammedCircuit(!ignoreCircuit);
    }

    public static void resetForTesting(@Nullable final Path overrideFile) {
        synchronized (LOCK) {
            configPathOverride = overrideFile;
            loaded = false;
            writeProgrammedCircuit = true;
        }
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (LOCK) {
            ensureLoadedLocked();
        }
    }

    private static void ensureLoadedLocked() {
        if (loaded) {
            return;
        }
        writeProgrammedCircuit = true;
        final Path path = resolveConfigPath();
        if (path != null && Files.isRegularFile(path)) {
            final Properties props = new Properties();
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
                final String raw = props.getProperty(KEY_WRITE_PROGRAMMED_CIRCUIT);
                if (raw != null) {
                    writeProgrammedCircuit = Boolean.parseBoolean(raw.trim());
                }
            } catch (final IOException e) {
                AppliedCompatibility.LOGGER.warn("Failed to read {}", path, e);
            }
        }
        loaded = true;
    }

    private static void saveLocked() {
        final Path path = resolveConfigPath();
        if (path == null) {
            return;
        }
        final Properties props = new Properties();
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            } catch (final IOException ignored) {
                // Overwrite with clean properties if existing file is unreadable.
            }
        }
        props.setProperty(KEY_WRITE_PROGRAMMED_CIRCUIT, Boolean.toString(writeProgrammedCircuit));
        try {
            final Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "AppliedCompatibility client preferences");
            }
        } catch (final IOException e) {
            AppliedCompatibility.LOGGER.warn("Failed to save {}", path, e);
        }
    }

    @Nullable
    private static Path resolveConfigPath() {
        final Path override = configPathOverride;
        if (override != null) {
            return override;
        }
        try {
            final File configDir = Loader.instance().getConfigDir();
            if (configDir != null) {
                return configDir.toPath().resolve(FILE_NAME);
            }
        } catch (final Throwable ignored) {
            // Fall through outside Forge runtime.
        }
        return Paths.get("config", FILE_NAME);
    }
}
