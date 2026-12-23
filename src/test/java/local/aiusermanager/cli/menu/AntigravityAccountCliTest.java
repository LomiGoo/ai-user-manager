package local.aiusermanager.cli.menu;

import local.aiusermanager.cli.input.MenuInput;

import local.aiusermanager.providers.antigravity.account.AntigravityAccountStore;
import local.aiusermanager.providers.antigravity.authentication.AntigravityAuthentication;
import local.aiusermanager.providers.antigravity.installation.AntigravityCliInstaller;
import local.aiusermanager.providers.antigravity.authentication.AntigravityGoogleSignIn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityAccountCliTest {
    @TempDir Path temp;

    @Test void activeVerifiedAccountSaysAlreadyLoggedInAndLaunchesDesktop() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        store.add("active@example.com");
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.AUTHENTICATED, "active@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "active@example.com")));
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command -> fail("no sign-in needed"));
        AtomicInteger launches = new AtomicInteger();
        String screen = run("1\n0\n", auth, signIn, store, launches);
        assertTrue(screen.contains("Already logged in."), screen);
        assertTrue(screen.contains("Started Gemini Antigravity Desktop for the selected Google account."), screen);
        assertTrue(screen.contains("Google Account 1 (active)"), screen);
        assertFalse(screen.contains("active@example.com"), screen);
        assertFalse(screen.contains("Antigravity uses one shared active Google sign-in across its desktop app and CLI."), screen);
        assertEquals(1, launches.get());
    }

    @Test void selectedSavedAccountSignsOutThenUsesOAuthAndVerifiesBeforeLaunch() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        store.add("current@example.com");
        store.add("target@example.com");
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.AUTHENTICATED, "current@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "current@example.com"),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "target@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "target@example.com")));
        List<List<String>> commands = new ArrayList<>();
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command -> {
            commands.add(command);
            return new AntigravityGoogleSignIn.CommandResult(0, "", false);
        });
        AtomicInteger launches = new AtomicInteger();
        String screen = run("2\ny\n0\n", auth, signIn, store, launches);
        assertEquals(List.of(List.of("agy", "logout"), List.of("agy", "login")), commands);
        assertTrue(screen.contains("Verified the selected Google account."), screen);
        assertTrue(screen.contains("Started Gemini Antigravity Desktop for the selected Google account."), screen);
        assertFalse(screen.contains("current@example.com"), screen);
        assertFalse(screen.contains("target@example.com"), screen);
        assertEquals(1, launches.get());
    }

    @Test void accountManagementUsesStableGenericLabelsAndHidesAllEmailAddresses() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("private-labels.txt"));
        store.add("first@example.com");
        store.add("second@example.com");
        String screen = run("0\n", authentication(List.of(
                account(AntigravityAuthentication.Status.AUTHENTICATED, "second@example.com"))),
                new AntigravityGoogleSignIn(() -> List.of("agy"), command -> fail("no sign-in needed")),
                store, new AtomicInteger());
        assertTrue(screen.contains("Google Account 1"), screen);
        assertTrue(screen.contains("Google Account 2 (active)"), screen);
        assertFalse(screen.contains("first@example.com"), screen);
        assertFalse(screen.contains("second@example.com"), screen);
    }

    @Test void wrongOAuthIdentityIsReportedAndDoesNotLaunch() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        store.add("current@example.com");
        store.add("target@example.com");
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.AUTHENTICATED, "current@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "current@example.com"),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "other@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "other@example.com")));
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(0, "", false));
        AtomicInteger launches = new AtomicInteger();
        String screen = run("2\ny\n0\n", auth, signIn, store, launches);
        assertTrue(screen.contains("Google authenticated a different account than the selected account."), screen);
        assertTrue(screen.contains("Desktop was not launched."), screen);
        assertFalse(screen.contains("other@example.com"), screen);
        assertFalse(screen.contains("target@example.com"), screen);
        assertEquals(0, launches.get());
        assertFalse(store.accounts().contains("other@example.com"));
    }

    @Test void addAccountDoesNotSaveOrLaunchWhenIdentityCannotBeVerified() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, null)));
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(0, "", false));
        AtomicInteger launches = new AtomicInteger();
        String screen = run("3\n0\n", auth, signIn, store, launches);
        assertTrue(screen.contains("identity cannot be verified; no account was saved"), screen);
        assertTrue(store.accounts().isEmpty());
        assertEquals(0, launches.get());
    }

    @Test void installsOfficialCliOnDemandWhenGoogleSignInIsRequested() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        AtomicBoolean installed = new AtomicBoolean();
        ArrayDeque<AntigravityAuthentication.Account> responses = new ArrayDeque<>(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "added@example.com"),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "added@example.com")));
        var auth = new AntigravityAuthentication((command, timeout) -> {
            assertTrue(installed.get());
            AntigravityAuthentication.Account next = responses.removeFirst();
            String stdout = next.email() == null ? "" : "Signed in as " + next.email() + " (Google OAuth).";
            int exitCode = next.status() == AntigravityAuthentication.Status.AUTHENTICATED ? 0 : 1;
            return new AntigravityAuthentication.CommandResult(exitCode, stdout, "", false);
        }, () -> installed.get() ? List.of("agy") : null);
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(0, "", false));
        AtomicInteger launches = new AtomicInteger();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        var cli = new AntigravityAccountCli(new MenuInput(new Scanner("3\n0\n")), new PrintStream(output), auth, signIn,
                store, launches::incrementAndGet, () -> {
                    installed.set(true);
                    return new AntigravityCliInstaller.Result(AntigravityCliInstaller.Status.INSTALLED,
                            Path.of("agy.exe"), "agy 1.6.3");
                });
        cli.run();
        String screen = output.toString(StandardCharsets.UTF_8);
        assertTrue(screen.contains("Running Google's official Antigravity CLI installer"), screen);
        assertTrue(store.accounts().contains("added@example.com"));
        assertEquals(0, launches.get());
    }

    @Test void verificationFailureShowsActionAndKeepsSavedAccountsAndSessionSignedOut() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("verification-required.txt"));
        store.add("saved@example.com");
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null)));
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(1,
                        "Account verification is required for your personal Antigravity plan. Verify your account to continue.", false));
        String screen = run("3\n0\n", auth, signIn, store, new AtomicInteger());

        assertTrue(screen.contains("ANTIGRAVITY ACCOUNT VERIFICATION REQUIRED"), screen);
        assertTrue(screen.contains("Google requires additional verification before this account can access its Antigravity plan."), screen);
        assertTrue(screen.contains("Complete verification in your browser, then try adding the account again."), screen);
        assertTrue(screen.contains("ACTIVE SESSION: Signed out."), screen);
        assertFalse(screen.contains("[OK] Saved verified Google account"), screen);
        assertEquals(List.of("saved@example.com"), store.accounts());
    }

    @Test void verificationFailureCanBeRetriedAfterBrowserVerification() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("verification-retry.txt"));
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "verified@example.com")));
        AtomicInteger loginAttempts = new AtomicInteger();
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command -> {
            int attempt = loginAttempts.incrementAndGet();
            if (attempt == 1) return new AntigravityGoogleSignIn.CommandResult(1, "VALIDATION_REQUIRED", false);
            return new AntigravityGoogleSignIn.CommandResult(0, "Sign-in complete", false);
        });

        String screen = run("3\n3\n0\n", auth, signIn, store, new AtomicInteger());

        assertTrue(screen.contains("ANTIGRAVITY ACCOUNT VERIFICATION REQUIRED"), screen);
        assertTrue(screen.contains("[OK] Saved the verified Google account."), screen);
        assertFalse(screen.contains("verified@example.com"), screen);
        assertEquals(2, loginAttempts.get());
        assertEquals(List.of("verified@example.com"), store.accounts());
    }

    @Test void rejectedVerificationSessionIsClearedBeforeItCanBeSaved() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("rejected-session.txt"));
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.AUTHENTICATED, "rejected@example.com"),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null)));
        List<List<String>> commands = new ArrayList<>();
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command -> {
            commands.add(command);
            return command.getLast().equals("login")
                    ? new AntigravityGoogleSignIn.CommandResult(1, "VALIDATION_REQUIRED", false)
                    : new AntigravityGoogleSignIn.CommandResult(0, "Signed out", false);
        });

        String screen = run("3\n0\n", auth, signIn, store, new AtomicInteger());

        assertTrue(screen.contains("ANTIGRAVITY ACCOUNT VERIFICATION REQUIRED"), screen);
        assertTrue(screen.contains("ACTIVE SESSION: Signed out."), screen);
        assertEquals(List.of(List.of("agy", "login"), List.of("agy", "logout")), commands);
        assertTrue(store.accounts().isEmpty());
    }

    @Test void browserFailureShowsShortMessageWithoutLeakingOauthUrl() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("browser-error.txt"));
        var auth = authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null)));
        var signIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(1,
                        "Failed to open browser https://accounts.google.com/o/oauth2/auth?code=private", false));

        String screen = run("3\n0\n", auth, signIn, store, new AtomicInteger());

        assertTrue(screen.contains("[WARN] Could not open Antigravity's Google sign-in page in your browser."), screen);
        assertFalse(screen.contains("accounts.google.com"), screen);
        assertFalse(screen.contains("private"), screen);
        assertTrue(store.accounts().isEmpty());
    }

    @Test void genericFailureAndTimeoutHaveSeparateShortMessages() throws Exception {
        var failedStore = new AntigravityAccountStore(temp.resolve("generic-error.txt"));
        var failedSignIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(1, "OAuth failed; https://accounts.google.com/private", false));
        String failedScreen = run("3\n0\n", signedOutTwiceThenSignedOut(), failedSignIn, failedStore, new AtomicInteger());
        assertTrue(failedScreen.contains("[WARN] Antigravity Google sign-in failed. Check the application log for details."), failedScreen);
        assertFalse(failedScreen.contains("accounts.google.com"), failedScreen);

        var timeoutStore = new AntigravityAccountStore(temp.resolve("timeout-error.txt"));
        var timeoutSignIn = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(-1, "", true));
        String timeoutScreen = run("3\n0\n", signedOutTwiceThenSignedOut(), timeoutSignIn, timeoutStore, new AtomicInteger());
        assertTrue(timeoutScreen.contains("[WARN] Antigravity Google sign-in timed out."), timeoutScreen);
    }

    private String run(String input, AntigravityAuthentication auth, AntigravityGoogleSignIn signIn,
                       AntigravityAccountStore store, AtomicInteger launches) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        new AntigravityAccountCli(new MenuInput(new Scanner(input)), new PrintStream(output), auth, signIn, store,
                launches::incrementAndGet).run();
        return output.toString(StandardCharsets.UTF_8);
    }

    private AntigravityAuthentication authentication(List<AntigravityAuthentication.Account> accounts) {
        ArrayDeque<AntigravityAuthentication.Account> responses = new ArrayDeque<>(accounts);
        AntigravityAuthentication.Account last = accounts.getLast();
        return new AntigravityAuthentication((command, timeout) -> {
            assertEquals(List.of("agy", "login", "--status"), command);
            assertEquals(Duration.ofSeconds(10), timeout);
            AntigravityAuthentication.Account account = responses.isEmpty() ? last : responses.removeFirst();
            String stdout = account.email() == null ? "" : "Signed in as " + account.email() + " (Google OAuth).";
            return new AntigravityAuthentication.CommandResult(
                    account.status() == AntigravityAuthentication.Status.AUTHENTICATED ? 0 : 1, stdout, "", false);
        }, () -> List.of("agy"));
    }

    private AntigravityAuthentication signedOutTwiceThenSignedOut() {
        return authentication(List.of(
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null),
                account(AntigravityAuthentication.Status.NOT_AUTHENTICATED, null)));
    }

    private AntigravityAuthentication.Account account(AntigravityAuthentication.Status status, String email) {
        return new AntigravityAuthentication.Account(status, email);
    }
}
