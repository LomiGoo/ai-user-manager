package local.aiusermanager.cli.formatter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UsageProgressBarTest {
    private final UsageProgressBar bar = new UsageProgressBar();

    @Test void showsRemainingQuotaWithAConsistentAsciiWidthAndExactPercentage() {
        assertEquals("[###########---] 75%", bar.format(25.0));
        assertEquals("[######--------] 42%", bar.format(58.0));
        assertEquals("[--------------] 0%", bar.format(100.0));
        assertEquals("[##############] 100%", bar.format(0.0));
        assertEquals("[##########----] 74.5%", bar.format(25.5));
    }

    @Test void neverFillsInUnavailableOrInvalidUsage() {
        assertEquals("Unavailable", bar.format(null));
        assertEquals("Unavailable", bar.format(Double.NaN));
        assertEquals("Unavailable", bar.format(-1.0));
        assertEquals("Unavailable", bar.format(101.0));
    }

    @Test void formatsConsumedPercentageForSourcesThatReportRemainingQuota() {
        assertEquals("[####----------] 28%", bar.formatUsedPercent(28.0));
        assertEquals("[#######-------] 50%", bar.formatUsedPercent(50.0));
        assertEquals("[--------------] 0%", bar.formatUsedPercent(0.0));
        assertEquals("[##############] 100%", bar.formatUsedPercent(100.0));
        assertEquals("Unavailable", bar.formatUsedPercent(Double.NaN));
    }

    @Test void formatsAntigravityRemainingQuotaDirectly() {
        assertEquals("[--------------] 0%", bar.formatRemainingPercent(0.0));
        assertEquals("[####----------] 25%", bar.formatRemainingPercent(25.0));
        assertEquals("[#######-------] 50%", bar.formatRemainingPercent(50.0));
        assertEquals("[###########---] 75%", bar.formatRemainingPercent(75.0));
        assertEquals("[##############] 100%", bar.formatRemainingPercent(100.0));
        assertEquals("Unavailable", bar.formatRemainingPercent(null));
        assertEquals("Unavailable", bar.formatRemainingPercent(Double.NaN));
    }
}
