package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Formats millibucket (mB) fluid quantities into Bucket (B) display strings.
 * <p>
 * {@link #formatBuckets(long)} produces full tooltip-ready strings with exact {@code B} precision
 * alongside grouped {@code mB} values (e.g. {@code "1.5 B (1,500 mB)"}, {@code "0.144 B (144 mB)"}).
 * {@link #formatCompactBucketBadge(long)} produces ultra-short bucket badges (typically 2-5
 * characters, e.g. {@code "1B"}, {@code "1.5B"}, {@code "0.14B"}, {@code "0.02B"}, {@code "1kB"})
 * for 18x18 AE-style grid slot corners.
 * {@link #formatCompactBuckets(long)} preserves exact precision below 1000 B and applies compact
 * SI prefixes ({@code kB}, {@code MB}, {@code GB}, {@code TB}) for larger quantities.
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

    private static final long[] BADGE_DIVISORS_BUCKETS = {
        1_000L,                 // kB
        1_000_000L,             // MB
        1_000_000_000L,         // GB
        1_000_000_000_000L,     // TB
        1_000_000_000_000_000L  // PB
    };

    private static final String[] BADGE_UNITS = {
        "kB",
        "MB",
        "GB",
        "TB",
        "PB"
    };

    private static final long[] ITEM_BADGE_DIVISORS = {
        1_000L,
        1_000_000L,
        1_000_000_000L,
        1_000_000_000_000L,
        1_000_000_000_000_000L,
        1_000_000_000_000_000_000L
    };

    private static final String[] ITEM_BADGE_UNITS = {
        "K",
        "M",
        "G",
        "T",
        "P",
        "E"
    };

    private FluidAmountFormatter() {
    }

    /**
     * Formats {@code mb} for full tooltip display with exact {@code B} precision and comma-grouped
     * {@code mB} in parentheses.
     * Examples: {@code 0 -> "0 B (0 mB)"}, {@code 1 -> "0.001 B (1 mB)"},
     * {@code 16 -> "0.016 B (16 mB)"}, {@code 144 -> "0.144 B (144 mB)"},
     * {@code 1000 -> "1 B (1,000 mB)"}, {@code 1500 -> "1.5 B (1,500 mB)"},
     * {@code 1000000 -> "1,000 B (1,000,000 mB)"}.
     */
    public static String formatBuckets(long mb) {
        if (mb == 0L) {
            return "0 B (0 mB)";
        }
        boolean negative = mb < 0L;
        long whole = mb / MB_PER_BUCKET;
        long frac = mb % MB_PER_BUCKET;
        if (negative) {
            whole = -whole;
            frac = -frac;
        }

        StringBuilder sb = new StringBuilder(48);
        if (negative) {
            sb.append('-');
        }
        appendGroupedLong(sb, whole);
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
        sb.append(" B (");
        appendGroupedLong(sb, mb);
        sb.append(" mB)");
        return sb.toString();
    }

    /**
     * Formats {@code mb} into an ultra-short bucket badge suitable for the bottom-right corner of
     * an 18x18 AE-style grid slot (at most 5 characters for all non-negative {@code long} values).
     * <p>
     * Examples: {@code 0 -> "0B"}, {@code 1 -> ".001B"}, {@code 16 -> "0.02B"},
     * {@code 144 -> "0.14B"}, {@code 1000 -> "1B"}, {@code 1500 -> "1.5B"},
     * {@code 1000000 -> "1kB"}, {@code 1500000 -> "1.5kB"}, {@code 1000000000 -> "1MB"}.
     */
    public static String formatCompactBucketBadge(long mb) {
        if (mb == 0L) {
            return "0B";
        }
        boolean negative = mb < 0L;
        // Divide by 1000 first so Long.MIN_VALUE cannot overflow on negation.
        long absBuckets = negative ? -(mb / MB_PER_BUCKET) : (mb / MB_PER_BUCKET);
        long absRemMb = negative ? -(mb % MB_PER_BUCKET) : (mb % MB_PER_BUCKET);

        StringBuilder sb = new StringBuilder(8);
        if (negative) {
            sb.append('-');
        }

        if (absBuckets == 0L) {
            if (absRemMb < 10L) {
                sb.append(".00").append(absRemMb).append('B');
                return sb.toString();
            }
            long hundredths = (absRemMb + 5L) / 10L;
            if (hundredths >= 100L) {
                sb.append("1B");
                return sb.toString();
            }
            sb.append("0.");
            if (hundredths < 10L) {
                sb.append('0');
            }
            sb.append(hundredths);
            trimTrailingZeros(sb);
            sb.append('B');
            return sb.toString();
        }

        if (absBuckets < 10L) {
            long totalHundredths = absBuckets * 100L + (absRemMb + 5L) / 10L;
            if (totalHundredths >= 1_000L) {
                sb.append("10B");
                return sb.toString();
            }
            long whole = totalHundredths / 100L;
            long frac = totalHundredths % 100L;
            sb.append(whole);
            if (frac != 0L) {
                sb.append('.');
                if (frac < 10L) {
                    sb.append('0');
                }
                sb.append(frac);
                trimTrailingZeros(sb);
            }
            sb.append('B');
            return sb.toString();
        }

        if (absBuckets < 100L) {
            long totalTenths = absBuckets * 10L + (absRemMb + 50L) / 100L;
            if (totalTenths >= 1_000L) {
                sb.append("100B");
                return sb.toString();
            }
            long whole = totalTenths / 10L;
            long frac = totalTenths % 10L;
            sb.append(whole);
            if (frac != 0L) {
                sb.append('.').append(frac);
            }
            sb.append('B');
            return sb.toString();
        }

        if (absBuckets < 1_000L) {
            long roundedBuckets = absBuckets + (absRemMb >= 500L ? 1L : 0L);
            if (roundedBuckets >= 1_000L) {
                sb.append("1kB");
                return sb.toString();
            }
            sb.append(roundedBuckets).append('B');
            return sb.toString();
        }

        int unitIdx = 0;
        for (int i = BADGE_DIVISORS_BUCKETS.length - 1; i >= 0; i--) {
            if (absBuckets >= BADGE_DIVISORS_BUCKETS[i]) {
                unitIdx = i;
                break;
            }
        }
        long div = BADGE_DIVISORS_BUCKETS[unitIdx];
        long whole = absBuckets / div;
        long remBuckets = absBuckets % div;

        if (whole < 10L) {
            long tenthStep = div / 10L;
            long halfTenth = div / 20L;
            long tenths = (remBuckets + halfTenth) / tenthStep;
            if (tenths >= 10L) {
                whole++;
                tenths = 0L;
            }
            sb.append(whole);
            if (tenths != 0L) {
                sb.append('.').append(tenths);
            }
            sb.append(BADGE_UNITS[unitIdx]);
            return sb.toString();
        }

        long rounded = whole + (remBuckets >= (div / 2L) ? 1L : 0L);
        if (rounded >= 1_000L && unitIdx + 1 < BADGE_UNITS.length) {
            sb.append('1').append(BADGE_UNITS[unitIdx + 1]);
            return sb.toString();
        }
        sb.append(rounded).append(BADGE_UNITS[unitIdx]);
        return sb.toString();
    }

    /**
     * Formats {@code mb} using exact {@code B} below 1000 B and compact {@code kB}/{@code MB}/
     * {@code GB}/{@code TB} suffixes at or above 1000 B (up to two decimal places, trailing zeros
     * stripped).
     */
    public static String formatCompactBuckets(long mb) {
        if (mb > -COMPACT_THRESHOLD_MB && mb < COMPACT_THRESHOLD_MB) {
            return formatExactBucketsOnly(mb);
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
        return formatExactBucketsOnly(mb);
    }

    private static String formatExactBucketsOnly(long mb) {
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
     * Formats an item count into an AE2-style compact corner badge (e.g. {@code "64"}, {@code "512"},
     * {@code "1K"}, {@code "4.5K"}, {@code "12K"}, {@code "1.2M"}), at most 5 characters for all
     * non-negative {@code long} values.
     */
    public static String formatCompactItemBadge(long count) {
        if (count == 0L) {
            return "0";
        }
        boolean negative = count < 0L;
        if (!negative && count < 1_000L) {
            return Long.toString(count);
        }
        if (negative && count > -1_000L) {
            return Long.toString(count);
        }

        int unitIdx = 0;
        for (int i = ITEM_BADGE_DIVISORS.length - 1; i >= 0; i--) {
            long div = ITEM_BADGE_DIVISORS[i];
            if (negative ? (count <= -div) : (count >= div)) {
                unitIdx = i;
                break;
            }
        }

        long div = ITEM_BADGE_DIVISORS[unitIdx];
        long whole = negative ? -(count / div) : (count / div);
        long rem = negative ? -(count % div) : (count % div);

        StringBuilder sb = new StringBuilder(8);
        if (negative) {
            sb.append('-');
        }
        if (whole < 10L) {
            long tenthStep = div / 10L;
            long halfTenth = div / 20L;
            long tenths = (rem + halfTenth) / tenthStep;
            if (tenths >= 10L) {
                whole++;
                tenths = 0L;
            }
            sb.append(whole);
            if (tenths != 0L) {
                sb.append('.').append(tenths);
            }
            sb.append(ITEM_BADGE_UNITS[unitIdx]);
            return sb.toString();
        }

        long rounded = whole + (rem >= (div / 2L) ? 1L : 0L);
        if (rounded >= 1_000L && unitIdx + 1 < ITEM_BADGE_UNITS.length) {
            sb.append('1').append(ITEM_BADGE_UNITS[unitIdx + 1]);
            return sb.toString();
        }
        sb.append(rounded).append(ITEM_BADGE_UNITS[unitIdx]);
        return sb.toString();
    }

    /** Formats a signed {@code long} with comma thousands separators (e.g. {@code 12345 -> "12,345"}). */
    public static String formatGroupedLong(long value) {
        StringBuilder sb = new StringBuilder(28);
        appendGroupedLong(sb, value);
        return sb.toString();
    }

    private static void appendGroupedLong(StringBuilder sb, long value) {
        String digits = Long.toString(value);
        int start = 0;
        if (digits.charAt(0) == '-') {
            sb.append('-');
            start = 1;
        }
        int len = digits.length() - start;
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                sb.append(',');
            }
            sb.append(digits.charAt(start + i));
        }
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
