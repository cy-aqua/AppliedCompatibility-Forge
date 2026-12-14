package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.function.ToIntFunction;

final class AssemblyLayout {
    static final int ROWS = 4, COLUMN = 78, GAP = 6, STOCK = 84;
    static int column(boolean fluid) { return fluid ? 7 + COLUMN + GAP : 7; }
    static int grid(boolean fluid) { return fluid ? 192 : 8; }
    static int clamp(int offset, int count) {
        return Math.max(0, Math.min(offset, count - ROWS));
    }
    static int thumb(int count) {
        return count <= ROWS ? 70 : Math.max(8, Math.round(280f / count));
    }

    private static final String[] UNITS = {"", "k", "M", "G", "T", "P", "E"};

    static String amount(long count, boolean fluid, int width, ToIntFunction<String> measure) {
        String unit = fluid ? count < 1000 ? " mB" : " B" : "";
        String exact = String.format(Locale.ROOT, "%,d", count) + unit;
        if (count < (fluid ? 1000 : 10000) && measure.applyAsInt(exact) <= width) return exact;
        BigDecimal number = BigDecimal.valueOf(count, fluid && count >= 1000 ? 3 : 0);
        for (int precision = 3; precision > 0; precision--) {
            BigDecimal shortValue = number.round(new MathContext(precision));
            int scale = 0;
            for (; shortValue.compareTo(BigDecimal.valueOf(1000)) >= 0; scale++) {
                shortValue = shortValue.movePointLeft(3);
            }
            String text = shortValue.stripTrailingZeros().toPlainString() + UNITS[scale] + unit;
            if (measure.applyAsInt(text) <= width) return text;
        }
        return number.round(new MathContext(1)).toString().replace("E+", "e") + unit.trim();
    }
}
