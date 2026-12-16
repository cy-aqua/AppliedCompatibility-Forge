package github.formlessdragon.appcompat.client;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side null {@link SoundEvent} and {@link ISound} guard used by early vanilla mixins to
 * prevent crashes when a block or mod supplies an uninitialized {@code null} sound reference.
 */
@SideOnly(Side.CLIENT)
public final class ClientSoundGuard {

    private static final Logger LOGGER = LogManager.getLogger("AppliedCompatibility");
    private static final int MAX_LOGGED_KEYS = 64;
    private static final Set<String> WARNED_KEYS = ConcurrentHashMap.newKeySet();

    private ClientSoundGuard() {
    }

    public static boolean isValidSoundEvent(@Nullable final SoundEvent soundEvent) {
        return soundEvent != null && soundEvent.getSoundName() != null;
    }

    public static boolean shouldPlaySoundEvent(final String source, @Nullable final SoundEvent soundEvent) {
        if (isValidSoundEvent(soundEvent)) {
            return true;
        }
        final String detail = soundEvent == null ? "null SoundEvent" : "SoundEvent with null sound name";
        warnOnce(source, detail);
        return false;
    }

    public static boolean isValidSound(@Nullable final ISound sound) {
        return sound != null && sound.getSoundLocation() != null;
    }

    public static boolean shouldPlaySound(final String source, @Nullable final ISound sound) {
        if (isValidSound(sound)) {
            return true;
        }
        final String detail = sound == null
            ? "null ISound"
            : "ISound with null location (" + sound.getClass().getName() + ")";
        warnOnce(source, detail);
        return false;
    }

    /**
     * Builds a {@link PositionedSoundRecord} for {@code PlayerControllerMP.onPlayerDamageBlock}
     * only when the supplied {@link SoundEvent} (and category/position) are valid; returns
     * {@code null} otherwise so {@code SoundHandler.playSound} safely ignores it.
     */
    @Nullable
    public static PositionedSoundRecord createBlockHitSound(
        @Nullable final SoundEvent soundIn,
        @Nullable final SoundCategory categoryIn,
        final float volumeIn,
        final float pitchIn,
        @Nullable final BlockPos pos
    ) {
        if (!shouldPlaySoundEvent("PlayerControllerMP.onPlayerDamageBlock", soundIn)) {
            return null;
        }
        if (categoryIn == null || pos == null) {
            warnOnce("PlayerControllerMP.onPlayerDamageBlock", "null sound category or block pos");
            return null;
        }
        return new PositionedSoundRecord(soundIn, categoryIn, volumeIn, pitchIn, pos);
    }

    private static void warnOnce(final String source, final String detail) {
        final String key = source + ":" + detail;
        if (WARNED_KEYS.size() < MAX_LOGGED_KEYS && WARNED_KEYS.add(key)) {
            LOGGER.warn("Suppressed invalid client sound in {}: {}", source, detail);
        }
    }

    static void resetWarningsForTesting() {
        WARNED_KEYS.clear();
    }

    static int warningCountForTesting() {
        return WARNED_KEYS.size();
    }
}
