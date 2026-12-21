package local.codex.tracker.cli;

import java.math.BigDecimal;

/** ASCII bar showing remaining quota from the server-reported consumed percentage. */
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
}
