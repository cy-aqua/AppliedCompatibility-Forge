package github.formlessdragon.appcompat.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.jetbrains.annotations.Nullable;

/**
 * Allows the unmodified {@code ymadditions} Cleanroom release jar (compiled with JDK 25,
 * classfile major version {@code 69}, using only Java 8/21 APIs and bytecode) to load cleanly on
 * Java 21 runtimes ({@code major <= 65}) without modifying the upstream jar.
 * <p>
 * Scoped strictly to {@code com.xinyihl.ymadditions.*} and completely no-op when running on JDK 25+
 * or when the classfile major version is already supported by the current JVM.
 */
public final class YmAdditionsClassVersionTransformer implements IClassTransformer {

    public static final String TARGET_PACKAGE_PREFIX = "com.xinyihl.ymadditions.";
    private static final int CLASSFILE_MAJOR_OFFSET = 44;
    private static final int MAX_SUPPORTED_MAJOR = maxSupportedClassMajorVersion();

    @Override
    public byte[] transform(final String name, final String transformedName, final byte[] basicClass) {
        final String className = transformedName != null ? transformedName : name;
        return downgradeClassVersionIfNeeded(className, basicClass, MAX_SUPPORTED_MAJOR);
    }

    /**
     * Returns the maximum JVM classfile major version supported by the running JVM
     * (e.g., Java 21 -> {@code 65}, Java 25 -> {@code 69}).
     */
    public static int maxSupportedClassMajorVersion() {
        return Runtime.version().feature() + CLASSFILE_MAJOR_OFFSET;
    }

    /**
     * Patches classfile major version bytes {@code [6..7]} down to {@code maxSupportedMajor} for
     * {@code com.xinyihl.ymadditions.*} classes whose bytecode targets a newer classfile version
     * than the active JVM.
     */
    public static byte[] downgradeClassVersionIfNeeded(@Nullable final String className,
                                                       @Nullable final byte[] bytecode,
                                                       final int maxSupportedMajor) {
        if (bytecode == null || bytecode.length < 8 || className == null) {
            return bytecode;
        }
        if (!className.startsWith(TARGET_PACKAGE_PREFIX)) {
            return bytecode;
        }
        if (!hasClassFileMagic(bytecode)) {
            return bytecode;
        }
        final int major = readUnsignedShort(bytecode, 6);
        if (major <= maxSupportedMajor || maxSupportedMajor < 52) {
            return bytecode;
        }
        final byte[] patched = bytecode.clone();
        patched[4] = 0;
        patched[5] = 0;
        patched[6] = (byte) ((maxSupportedMajor >>> 8) & 0xFF);
        patched[7] = (byte) (maxSupportedMajor & 0xFF);
        return patched;
    }

    private static boolean hasClassFileMagic(final byte[] bytes) {
        return (bytes[0] & 0xFF) == 0xCA
            && (bytes[1] & 0xFF) == 0xFE
            && (bytes[2] & 0xFF) == 0xBA
            && (bytes[3] & 0xFF) == 0xBE;
    }

    private static int readUnsignedShort(final byte[] bytes, final int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }
}
