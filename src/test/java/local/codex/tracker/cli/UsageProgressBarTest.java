package local.codex.tracker.cli;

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
}
