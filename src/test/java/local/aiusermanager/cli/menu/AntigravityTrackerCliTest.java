package local.aiusermanager.cli.menu;

import local.aiusermanager.cli.input.MenuInput;

import local.aiusermanager.providers.antigravity.authentication.AntigravityAuthentication;
import local.aiusermanager.providers.antigravity.account.AntigravityAccountStore;
import local.aiusermanager.providers.antigravity.installation.AntigravityCliInstaller;
import local.aiusermanager.providers.antigravity.usage.AntigravityUsage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityTrackerCliTest {
    @TempDir Path temp;

    @Test void rendersRemainingQuotaPercentAndMatchingReset() {
        String json = "{\"command\":{\"data\":{\"groups\":[{\"name\":\"Gemini Models\",\"buckets\":[{\"name\":\"Weekly Limit Remaining\",\"remaining_fraction\":0.72,\"reset_time\":\"2030-01-22T03:00:00Z\"},{\"name\":\"Five-hour Limit Remaining\",\"remaining_fraction\":0.50,\"reset_time\":\"2030-01-23T03:00:00Z\"},{\"name\":\"Quarter Remaining\",\"remaining_fraction\":0.25,\"reset_time\":\"2030-01-24T03:00:00Z\"},{\"name\":\"Three-quarter Remaining\",\"remaining_fraction\":0.75,\"reset_time\":\"2030-01-25T03:00:00Z\"}]}]}}}";
        var usage = new AntigravityUsage((command, timeout) -> new AntigravityUsage.CommandResult(0, json, "", false), () -> List.of("agy"));
        var auth = new AntigravityAuthentication((command, timeout) -> new AntigravityAuthentication.CommandResult(
                0, "Signed in as account@example.com (Google OAuth).", "", false), () -> List.of("agy"));
        String screen = render(usage, auth, () -> readySetup());
        assertTrue(screen.contains("GEMINI ANTIGRAVITY USAGE TRACKER"), screen);
        assertTrue(screen.contains("Google Account 1"), screen);
        assertFalse(screen.contains("account@example.com"), screen);
        assertTrue(screen.contains("ACCOUNT"), screen);
        assertTrue(screen.contains("RESET DATE"), screen);
        assertTrue(screen.contains("TIME"), screen);
        assertTrue(screen.contains("REMAINING"), screen);
        assertFalse(screen.contains("PLAN"), screen);
        assertFalse(screen.contains("QUOTA"), screen);
        assertTrue(screen.contains("[##########----] 72%"), screen);
        assertEquals(1, screen.lines().filter(line -> line.contains("Google Account 1 ")).count(), screen);
        assertTrue(screen.contains("January 22, 2030"), screen);
        assertTrue(screen.contains("11:00 AM"), screen);
        assertFalse(screen.contains("Plan:"), screen);
        assertTrue(screen.contains("[0]  Back to Usage Tracker"), screen);
    }

    @Test void authAndQuotaUnavailableAreShownWithoutFabricatedData() {
        var usage = new AntigravityUsage((command, timeout) -> new AntigravityUsage.CommandResult(0, "{}", "", false), () -> List.of("agy"));
        var auth = new AntigravityAuthentication((command, timeout) -> new AntigravityAuthentication.CommandResult(1, "", "", false), () -> List.of("agy"));
        String screen = render(usage, auth, () -> readySetup());
        assertTrue(screen.contains("Antigravity is signed out"), screen);
        assertFalse(screen.contains("Quota information unavailable from agy usage --json."), screen);
        assertTrue(screen.contains("Not yet tracked"), screen);
        assertFalse(screen.contains("[--------------] 0%"), screen);
    }

    @Test void installationFailureShowsOfficialManualInstructions() {
        var usage = new AntigravityUsage((command, timeout) -> fail("usage should not run"), () -> null);
        var auth = new AntigravityAuthentication((command, timeout) -> fail("auth should not run"), () -> null);
        java.util.function.Supplier<AntigravityCliInstaller.Result> failed = () ->
                new AntigravityCliInstaller.Result(AntigravityCliInstaller.Status.INSTALL_FAILED, null, "failed");
        String screen = render(usage, auth, failed);
        assertTrue(screen.contains("Could not install Antigravity CLI"), screen);
        assertTrue(screen.contains("install.ps1"), screen);
        assertTrue(screen.contains("agy --version"), screen);
    }

    @Test void usageTrackerShowsBothProvidersOnOneScreenAndBackNavigationWorks() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        var usage = new AntigravityUsage((command, timeout) -> fail("agy is absent"), () -> null);
        var auth = new AntigravityAuthentication((command, timeout) -> fail("agy is absent"), () -> null);
        try (var accounts = new local.aiusermanager.providers.codex.account.MultiAccountManager()) {
            var unavailable = new AntigravityCliInstaller.Result(
                    AntigravityCliInstaller.Status.UNSUPPORTED_PLATFORM, null, "not installed");
            var menu = new UsageTrackerCli(accounts, new MenuInput(new Scanner("0\n")),
                    new PrintStream(bytes), usage, auth, () -> unavailable,
                    new AntigravityAccountStore(temp.resolve("usage-tracker-accounts.txt")),
                    new local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore(temp.resolve("usage-tracker-cache.json")));
            menu.run();
        }
        String output = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("AI USAGE TRACKER"), output);
        assertTrue(output.contains("CODEX"), output);
        assertTrue(output.contains("GEMINI - ANTIGRAVITY"), output);
        assertTrue(output.contains("REMAINING"), output);
        assertFalse(output.contains("[R]  Refresh All"), output);
        assertTrue(output.contains("[0]  Back to Main Menu"), output);
        assertFalse(output.contains("GEMINI CLI"));
        assertFalse(output.contains("[1]  CODEX"), output);
        assertFalse(output.contains("[2]  GEMINI ANTIGRAVITY"), output);
    }

    private AntigravityCliInstaller.Result readySetup() {
        return new AntigravityCliInstaller.Result(AntigravityCliInstaller.Status.READY, Path.of("agy.exe"), "agy 1.6.3");
    }
    private String render(AntigravityUsage usage, AntigravityAuthentication auth,
                          java.util.function.Supplier<AntigravityCliInstaller.Result> setup) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        AntigravityAccountStore store = new AntigravityAccountStore(temp.resolve("accounts-" + System.nanoTime() + ".txt"));
        var usageStore = new local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore(temp.resolve("usage-" + System.nanoTime() + ".json"));
        try { store.add("account@example.com"); }
        catch (java.io.IOException e) { throw new AssertionError(e); }
        new AntigravityTrackerCli(new MenuInput(new Scanner("\n")), new PrintStream(bytes), usage, auth, store, usageStore, setup).run();
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test void twoSavedAccountsUseStablePrivateLabelsAndOnlyAttributeUsageToTheActiveIdentity() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("two-accounts.txt"));
        store.add("first@example.com");
        store.add("second@example.com");
        String json = "{\"command\":{\"data\":{\"groups\":[{\"name\":\"Gemini Models\",\"buckets\":[{\"name\":\"Weekly Limit Remaining\",\"remaining_fraction\":0.0,\"reset_time\":\"2030-01-22T03:00:00Z\"},{\"name\":\"Other Remaining\",\"remaining_fraction\":1.0,\"reset_time\":\"2030-01-23T03:00:00Z\"}]}]}}}";
        var usage = new AntigravityUsage((command, timeout) -> new AntigravityUsage.CommandResult(0, json, "", false), () -> List.of("agy"));
        var auth = new AntigravityAuthentication((command, timeout) -> new AntigravityAuthentication.CommandResult(
                0, "Signed in as second@example.com (Google OAuth).", "", false), () -> List.of("agy"));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        var usageStore = new local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore(temp.resolve("two-usage.json"));
        new AntigravityTrackerCli(new MenuInput(new Scanner("\n")), new PrintStream(bytes), usage, auth, store, usageStore, this::readySetup).run();
        String screen = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(screen.contains("Google Account 1"), screen);
        assertTrue(screen.contains("Google Account 2"), screen);
        assertTrue(screen.contains("Not yet tracked"), screen);
        assertEquals(1, screen.lines().filter(line -> line.contains("Google Account 2 ")).count(), screen);
        assertTrue(screen.contains("[--------------] 0%"), screen);
        assertFalse(screen.contains("first@example.com"), screen);
        assertFalse(screen.contains("second@example.com"), screen);
    }

    @Test void usageCacheCannotCreateRowsAndMultipleBucketsStillRenderOneRegisteredRow() throws Exception {
        var accounts = new AntigravityAccountStore(temp.resolve("registered-only.txt"));
        accounts.add("one@example.com");
        accounts.add("two@example.com");
        var cache = new local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore(temp.resolve("orphan-cache.json"));
        cache.save("one@example.com", usageResult(0.4, "2031-01-01T00:00:00Z"), java.time.Instant.now());
        cache.save("two@example.com", usageResult(0.6, "2031-02-01T00:00:00Z"), java.time.Instant.now());
        cache.save("unregistered@example.com", usageResult(0.9, "2031-03-01T00:00:00Z"), java.time.Instant.now());

        String screen = renderWithStores(accounts, cache,
                new AntigravityAuthentication((command, timeout) -> new AntigravityAuthentication.CommandResult(1, "", "", false),
                        () -> List.of("agy")),
                new AntigravityUsage((command, timeout) -> fail("no active account"), () -> List.of("agy")));

        assertEquals(2, screen.lines().filter(line -> line.startsWith("| Google Account ")).count(), screen);
        assertFalse(screen.contains("Google Account 3"), screen);
        assertEquals(3, cache.accounts().size());
    }

    private AntigravityUsage.Result usageResult(double remaining, String reset) {
        return new AntigravityUsage.Result(AntigravityUsage.Status.AVAILABLE,
                List.of(new AntigravityUsage.Quota("Gemini Models", "Weekly Limit Remaining", remaining, reset)));
    }

    private String renderWithStores(AntigravityAccountStore accounts,
                                    local.aiusermanager.providers.antigravity.usage.AntigravityUsageStore usageStore,
                                    AntigravityAuthentication auth, AntigravityUsage usage) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        new AntigravityTrackerCli(new MenuInput(new Scanner("\n")), new PrintStream(bytes), usage, auth,
                accounts, usageStore, this::readySetup).run();
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
