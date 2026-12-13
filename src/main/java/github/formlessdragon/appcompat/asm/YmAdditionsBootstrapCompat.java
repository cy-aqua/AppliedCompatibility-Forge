package github.formlessdragon.appcompat.asm;

import net.minecraftforge.fml.relauncher.CoreModManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * Allows the unmodified {@code ymadditions} Cleanroom release jar ({@code ModType: CRL}) to be
 * discovered by Forge 1.12.2 FML without modifying the upstream jar.
 * <p>
 * During {@code CoreModManager.discoverCoreMods}, Forge checks {@code ModType} in each jar's
 * {@code META-INF/MANIFEST.MF} and adds non-{@code FML} jars to
 * {@link CoreModManager#getIgnoredMods()}, causing {@code Loader.identifyMods} to skip them
 * silently. Running this helper in {@code IFMLLoadingPlugin.injectData} (after coremod discovery
 * finishes and before {@code Loader.identifyMods} runs) removes only verified {@code ymadditions}
 * jars from the ignored list.
 */
public final class YmAdditionsBootstrapCompat {

    private static final Logger LOGGER = LogManager.getLogger("AppCompat-YmAdditionsBootstrap");
    private static final Attributes.Name MOD_TYPE_ATTR = new Attributes.Name("ModType");

    private YmAdditionsBootstrapCompat() {
    }

    /**
     * Un-ignores verified {@code ymadditions} {@code ModType: CRL} jars from FML's live ignored
     * mod list.
     */
    public static List<String> unignoreYmAdditionsModFiles(@Nullable final File mcLocation) {
        try {
            final List<String> ignoredMods = CoreModManager.getIgnoredMods();
            if (ignoredMods == null || ignoredMods.isEmpty()) {
                return List.of();
            }
            final File baseDir = mcLocation != null ? mcLocation : new File(".");
            final File modsDir = new File(baseDir, "mods");
            final File versionedModsDir = new File(modsDir, "1.12.2");
            final List<String> restored = unignoreMatchingModFiles(ignoredMods, modsDir, versionedModsDir);
            for (int i = 0; i < restored.size(); i++) {
                LOGGER.info(
                    "Un-ignored Cleanroom mod jar [{}] for Forge FML discovery (with JDK21 classfile compatibility).",
                    restored.get(i)
                );
            }
            return restored;
        } catch (final Throwable t) {
            LOGGER.warn("Failed while checking ignored Cleanroom ymadditions jars", t);
            return List.of();
        }
    }

    /**
     * Package/testable core that removes verified {@code ymadditions} Cleanroom jars from
     * {@code ignoredMods}.
     */
    public static List<String> unignoreMatchingModFiles(final List<String> ignoredMods, final File... modDirs) {
        final List<String> restored = new ArrayList<>();
        if (ignoredMods == null || ignoredMods.isEmpty() || modDirs == null || modDirs.length == 0) {
            return restored;
        }
        final Iterator<String> it = ignoredMods.iterator();
        while (it.hasNext()) {
            final String fileName = it.next();
            if (fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            final File candidate = findExistingFile(fileName, modDirs);
            if (candidate != null && isCleanroomYmAdditionsJar(candidate)) {
                it.remove();
                restored.add(fileName);
            }
        }
        return restored;
    }

    /**
     * Returns {@code true} only when {@code jarFile} is a valid {@code ymadditions} mod archive
     * marked with {@code ModType: CRL} (and without {@code FML}).
     */
    public static boolean isCleanroomYmAdditionsJar(final File jarFile) {
        if (jarFile == null || !jarFile.isFile()) {
            return false;
        }
        try (JarFile jar = new JarFile(jarFile)) {
            final Manifest manifest = jar.getManifest();
            if (manifest == null) {
                return false;
            }
            final Attributes attrs = manifest.getMainAttributes();
            if (attrs == null) {
                return false;
            }
            final String modTypeValue = attrs.getValue(MOD_TYPE_ATTR);
            if (!isNonFmlCleanroomModType(modTypeValue)) {
                return false;
            }
            final JarEntry mcmodEntry = jar.getJarEntry("mcmod.info");
            if (mcmodEntry == null) {
                return false;
            }
            final String mcmodText = readEntryUtf8(jar, mcmodEntry);
            return containsYmAdditionsModId(mcmodText)
                && jar.getJarEntry("com/xinyihl/ymadditions/YMAdditions.class") != null;
        } catch (final IOException ignored) {
            return false;
        }
    }

    static boolean isNonFmlCleanroomModType(@Nullable final String modTypeValue) {
        if (modTypeValue == null || modTypeValue.trim().isEmpty()) {
            return false;
        }
        final String[] parts = modTypeValue.split(",");
        boolean hasCrl = false;
        for (int i = 0; i < parts.length; i++) {
            final String token = parts[i].trim();
            if ("FML".equals(token)) {
                return false;
            }
            if ("CRL".equals(token)) {
                hasCrl = true;
            }
        }
        return hasCrl;
    }

    static boolean containsYmAdditionsModId(@Nullable final String mcmodText) {
        if (mcmodText == null || mcmodText.isEmpty()) {
            return false;
        }
        final String compact = stripWhitespace(mcmodText);
        return compact.contains("\"modid\":\"ymadditions\"");
    }

    @Nullable
    private static File findExistingFile(final String fileName, final File[] modDirs) {
        for (int i = 0; i < modDirs.length; i++) {
            final File dir = modDirs[i];
            if (dir == null || !dir.isDirectory()) {
                continue;
            }
            final File file = new File(dir, fileName);
            if (file.isFile()) {
                return file;
            }
        }
        return null;
    }

    private static String readEntryUtf8(final JarFile jar, final JarEntry entry) throws IOException {
        try (InputStream in = jar.getInputStream(entry);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            final byte[] buf = new byte[4096];
            int read;
            while ((read = in.read(buf)) >= 0) {
                if (out.size() + read > 65536) {
                    out.write(buf, 0, Math.max(0, 65536 - out.size()));
                    break;
                }
                out.write(buf, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    private static String stripWhitespace(final String text) {
        final StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (!Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
