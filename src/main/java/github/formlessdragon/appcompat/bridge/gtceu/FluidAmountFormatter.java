package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Formats millibucket (mB) fluid quantities into Bucket (B) display strings.
 * <p>
 * {@link #formatBuckets(long)} always converts mB to exact B units and strips trailing fractional
 * zeros so small quantities (such as 1 mB or 144 mB) never lose precision.
 * {@link #formatCompactBuckets(long)} preserves exact precision below 1000 B and applies compact
 * SI prefixes ({@code kB}, {@code MB}, {@code GB}, {@code TB}) for larger quantities when tight
 * space is required.
 */
public final class FluidAmountFormatter {

    public static final long MB_PER_BUCKET = 1_000L;
    private static final long COMPACT_THRESHOLD_MB = 1_000_000L; // 1000 B

    private static final long[] COMPACT_DIVISORS_MB = {
        1_000_000_000_000_000L, // 1 TB = 10^12 B = 10^15 mB
        1_000_000_000_000L,     // 1 GB = 10^9 B  = 10^12 mB
        1_000_000_000L,         // 1 MB = 10^6 B  = 10^9 mB
        1_000_000L              // 1 kB = 10^3 B  = 10^6 mB
    };

    private static final String[] COMPACT_UNITS = {
        " TB",
        " GB",
        " MB",
        " kB"
    };

    private FluidAmountFormatter() {
    }

    /**
     * Converts {@code mb} to buckets ({@code B}) with exact precision and strips trailing zeros.
     * Examples: {@code 0 -> "0 B"}, {@code 1 -> "0.001 B"}, {@code 144 -> "0.144 B"},
     * {@code 1000 -> "1 B"}, {@code 1500 -> "1.5 B"}, {@code 1000000 -> "1000 B"}.
     */
    public static String formatBuckets(long mb) {
        if (mb == 0L) {
            return "0 B";
        }
        boolean negative = mb < 0L;
        long whole = mb / MB_PER_BUCKET;
        long frac = mb % MB_PER_BUCKET;
        if (negative) {
            whole = -whole;
            frac = -frac;
        }

        StringBuilder sb = new StringBuilder(28);
        if (negative) {
            sb.append('-');
        }
        sb.append(whole);
        if (frac != 0L) {
            sb.append('.');
            if (frac < 100L) {
                sb.append('0');
            }
            if (frac < 10L) {
                sb.append('0');
            }
            sb.append(frac);
            trimTrailingZeros(sb);
        }
        sb.append(" B");
        return sb.toString();
    }

    /**
     * Formats {@code mb} using exact {@code B} below 1000 B and compact {@code kB}/{@code MB}/
     * {@code GB}/{@code TB} suffixes at or above 1000 B (up to two decimal places, trailing zeros
     * stripped).
     */
    public static String formatCompactBuckets(long mb) {
        if (mb > -COMPACT_THRESHOLD_MB && mb < COMPACT_THRESHOLD_MB) {
            return formatBuckets(mb);
        }
        boolean negative = mb < 0L;
        // Divide by 1000 first so Long.MIN_VALUE cannot overflow on negation.
        long absMbDiv1000 = negative ? -(mb / MB_PER_BUCKET) : (mb / MB_PER_BUCKET);
        long absRemMb = negative ? -(mb % MB_PER_BUCKET) : (mb % MB_PER_BUCKET);

        for (int i = 0; i < COMPACT_DIVISORS_MB.length; i++) {
            long divisorBuckets = COMPACT_DIVISORS_MB[i] / MB_PER_BUCKET;
            if (absMbDiv1000 >= divisorBuckets) {
                long whole = absMbDiv1000 / divisorBuckets;
                long remBuckets = absMbDiv1000 % divisorBuckets;
                // Two decimal places (truncated toward zero to avoid falsely rounding up).
                long scaledHundredths = (remBuckets * 100L + (absRemMb * 100L) / MB_PER_BUCKET) / divisorBuckets;
                if (scaledHundredths >= 100L) {
                    whole += scaledHundredths / 100L;
                    scaledHundredths %= 100L;
                }
                StringBuilder sb = new StringBuilder(24);
                if (negative) {
                    sb.append('-');
                }
                sb.append(whole);
                if (scaledHundredths != 0L) {
                    sb.append('.');
                    if (scaledHundredths < 10L) {
                        sb.append('0');
                    }
                    sb.append(scaledHundredths);
                    trimTrailingZeros(sb);
                }
                sb.append(COMPACT_UNITS[i]);
                return sb.toString();
            }
        }
        return formatBuckets(mb);
    }

    private static void trimTrailingZeros(StringBuilder sb) {
        int end = sb.length();
        while (end > 0 && sb.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && sb.charAt(end - 1) == '.') {
            end--;
        }
        sb.setLength(end);
    }
}
