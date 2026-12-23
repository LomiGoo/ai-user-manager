package local.aiusermanager.cli.formatter;

import java.math.BigDecimal;

/** ASCII bars for quota remaining and quota consumed percentages. */
public final class UsageProgressBar {
    public static final int WIDTH = 14;

    public String format(Double consumedPercent) {
        if (consumedPercent == null || !Double.isFinite(consumedPercent)
                || consumedPercent < 0 || consumedPercent > 100) return "Unavailable";
        double remaining = 100.0 - consumedPercent;
        int filled = (int) Math.round(remaining * WIDTH / 100.0);
        String percentage = BigDecimal.valueOf(remaining).stripTrailingZeros().toPlainString();
        return "[" + "#".repeat(filled) + "-".repeat(WIDTH - filled) + "] " + percentage + "%";
    }

    /** Formats percent consumed, used by quota sources that report remaining fractions. */
    public String formatUsedPercent(Double usedPercent) {
        if (usedPercent == null || !Double.isFinite(usedPercent) || usedPercent < 0 || usedPercent > 100)
            return "Unavailable";
        return renderPercent(usedPercent);
    }

    /** Renders the quota remaining percentage directly without inverting it. */
    public String formatRemainingPercent(Double remainingPercent) {
        if (remainingPercent == null || !Double.isFinite(remainingPercent)
                || remainingPercent < 0 || remainingPercent > 100) return "Unavailable";
        return renderPercent(remainingPercent);
    }

    private String renderPercent(double percent) {
        double rounded = BigDecimal.valueOf(percent).setScale(1, java.math.RoundingMode.HALF_UP).doubleValue();
        int filled = (int) Math.round(rounded * WIDTH / 100.0);
        String percentage = BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString();
        return "[" + "#".repeat(filled) + "-".repeat(WIDTH - filled) + "] " + percentage + "%";
    }
}
