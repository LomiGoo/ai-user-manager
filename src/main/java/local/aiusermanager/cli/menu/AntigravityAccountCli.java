package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import local.aiusermanager.providers.antigravity.account.AntigravityAccountStore;
import local.aiusermanager.providers.antigravity.authentication.AntigravityAuthentication;
import local.aiusermanager.providers.antigravity.installation.AntigravityCliInstaller;
import local.aiusermanager.providers.antigravity.authentication.AntigravityGoogleSignIn;

import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.function.Supplier;

/** Manages remembered Google identities over Antigravity's single shared active session. */
public final class AntigravityAccountCli {
    private final MenuInput input;
    private final PrintStream output;
    private final AntigravityAuthentication authentication;
    private final AntigravityGoogleSignIn signIn;
    private final AntigravityAccountStore store;
    private final DesktopLaunch desktop;
    private final Supplier<AntigravityCliInstaller.Result> setup;
    private boolean verificationFailurePending;

    public AntigravityAccountCli(Scanner input, PrintStream output) {
        this(new MenuInput(input), output);
    }

    AntigravityAccountCli(MenuInput input, PrintStream output) {
        this(input, output, new AntigravityAuthentication(), new AntigravityGoogleSignIn(),
                new AntigravityAccountStore(), () -> new local.aiusermanager.providers.antigravity.launcher.AntigravityDesktopLauncher().launch(),
                new AntigravityCliInstaller()::ensureInstalled);
    }

    AntigravityAccountCli(MenuInput input, PrintStream output,
                          AntigravityAuthentication authentication,
                          AntigravityGoogleSignIn signIn,
                          AntigravityAccountStore store,
                          DesktopLaunch desktop) {
        this(input, output, authentication, signIn, store, desktop,
                () -> new AntigravityCliInstaller.Result(AntigravityCliInstaller.Status.READY, null, "agy ready"));
    }

    AntigravityAccountCli(MenuInput input, PrintStream output,
                          AntigravityAuthentication authentication,
                          AntigravityGoogleSignIn signIn,
                          AntigravityAccountStore store,
                          DesktopLaunch desktop,
                          Supplier<AntigravityCliInstaller.Result> setup) {
        this.input = input;
        this.output = output;
        this.authentication = authentication;
        this.signIn = signIn;
        this.store = store;
        this.desktop = desktop;
        this.setup = setup;
    }

    public void run() {
        while (true) {
            View view = readView();
            render(view);
            String choice = input.readLine();
            if (choice == null || choice.trim().equals("0")) return;
            output.println();
            Integer selected;
            try { selected = Integer.valueOf(choice.trim()); }
            catch (NumberFormatException e) { selected = null; }
            int addAccountChoice = Math.max(3, view.accounts().size() + 1);
            if (selected != null && selected >= 1 && selected <= view.accounts().size()) {
                selectAccount(view.accounts().get(selected - 1));
            } else if (selected != null && selected == addAccountChoice) {
                addAccount();
            } else {
                output.println("[WARN] Choose a listed option.");
            }
        }
    }

    private View readView() {
        List<String> accounts = List.of();
        String storeError = null;
        try { accounts = store.accounts(); }
        catch (IOException e) { storeError = "Saved Google account labels could not be read."; }
        AntigravityAuthentication.Account active = authentication.checkAccount();
        if (active.status() == AntigravityAuthentication.Status.NOT_AUTHENTICATED) verificationFailurePending = false;
        return new View(accounts, active, storeError);
    }

    private void render(View view) {
        List<String> body = new ArrayList<>(List.of("", "GOOGLE ACCOUNTS", ""));
        if (view.accounts().isEmpty()) body.add("No verified Google account labels are saved.");
        else {
            for (int i = 0; i < view.accounts().size(); i++) {
                String email = view.accounts().get(i);
                String active = view.authentication().status() == AntigravityAuthentication.Status.AUTHENTICATED
                        && view.authentication().email() != null
                        && email.equalsIgnoreCase(view.authentication().email()) ? " (active)" : "";
                TerminalMenu.addOption(body, String.valueOf(i + 1), AntigravityAccountLabels.label(i) + active);
            }
        }
        TerminalMenu.addOption(body, String.valueOf(Math.max(3, view.accounts().size() + 1)), "Add Google Account");
        body.add("");
        body.add(authenticationLine(view.authentication(), view.accounts()));
        if (view.storeError() != null) body.add("[WARN] " + view.storeError());
        body.add("");
        body.add("");
        body.add(TerminalMenu.DIVIDER);
        body.add("NAVIGATION");
        body.add("");
        TerminalMenu.addOption(body, "0", "Back");
        TerminalMenu.render(output, "GEMINI ANTIGRAVITY", body, "Select an option: ");
    }

    private String authenticationLine(AntigravityAuthentication.Account account, List<String> accounts) {
        return switch (account.status()) {
            case AUTHENTICATED -> account.email() == null
                    ? "ACTIVE SESSION: Google identity unavailable from agy login --status."
                    : "ACTIVE SESSION: " + AntigravityAccountLabels.forEmail(accounts, account.email());
            case NOT_AUTHENTICATED -> "ACTIVE SESSION: Signed out.";
            case EXPIRED -> "ACTIVE SESSION: Sign-in expired.";
            case CLI_MISSING -> "ACTIVE SESSION: agy CLI is not installed.";
            case TIMEOUT, COMMAND_FAILED -> "ACTIVE SESSION: Status could not be verified.";
        };
    }

    private void selectAccount(String expectedEmail) {
        AntigravityAuthentication.Account active = prepareAuthentication();
        if (active == null) return;
        if (active.status() == AntigravityAuthentication.Status.AUTHENTICATED
                && active.email() != null && expectedEmail.equalsIgnoreCase(active.email())) {
            output.println("Already logged in.");
            launch(expectedEmail);
            return;
        }
        if (!canSafelyStartLogin(active)) return;
        completeLogin(expectedEmail);
    }

    private void addAccount() {
        AntigravityAuthentication.Account active = prepareAuthentication();
        if (active == null || !canSafelyStartLogin(active)) return;
        completeLogin(null);
    }

    private AntigravityAuthentication.Account prepareAuthentication() {
        AntigravityAuthentication.Account active = authentication.checkAccount();
        if (active.status() != AntigravityAuthentication.Status.CLI_MISSING) return active;
        output.println("Antigravity CLI (agy) is required for Google's supported sign-in flow.");
        output.println("Running Google's official Antigravity CLI installer.");
        AntigravityCliInstaller.Result result;
        try { result = setup.get(); }
        catch (RuntimeException e) {
            output.println("[WARN] Google's official Antigravity CLI installer failed.");
            output.println("Manual installation: irm https://antigravity.google/cli/install.ps1 | iex");
            return null;
        }
        if (!result.ready()) {
            output.println("[WARN] Could not prepare Antigravity CLI. Check the application log for details.");
            output.println("Manual installation: irm https://antigravity.google/cli/install.ps1 | iex");
            return null;
        }
        active = authentication.checkAccount();
        if (active.status() == AntigravityAuthentication.Status.CLI_MISSING) {
            output.println("[WARN] Antigravity CLI is still unavailable after installation.");
            return null;
        }
        return active;
    }

    private boolean canSafelyStartLogin(AntigravityAuthentication.Account active) {
        if (active.status() == AntigravityAuthentication.Status.AUTHENTICATED
                || active.status() == AntigravityAuthentication.Status.EXPIRED) {
            String identity = active.email() == null ? "an unverified Antigravity session" : "the active Google account";
            output.println("Switching Google accounts signs out Antigravity's shared active session (" + identity + ").");
            output.print("Continue to Google's official sign-in? [y/N] ");
            String answer = input.readLine();
            if (answer == null || !(answer.trim().equalsIgnoreCase("y") || answer.trim().equalsIgnoreCase("yes"))) {
                output.println("[INFO] Account switch cancelled.");
                return false;
            }
            AntigravityGoogleSignIn.Result logout = signIn.logout();
            if (!logout.succeeded()) {
                output.println("[WARN] Antigravity sign-out failed; no account was changed.");
                return false;
            }
            AntigravityAuthentication.Account afterLogout = authentication.checkAccount();
            if (afterLogout.status() != AntigravityAuthentication.Status.NOT_AUTHENTICATED) {
                output.println("[WARN] Antigravity did not confirm sign-out; Google sign-in was not started.");
                return false;
            }
        } else if (active.status() != AntigravityAuthentication.Status.NOT_AUTHENTICATED) {
            output.println("[WARN] Current Antigravity session status is unavailable. No sign-in or sign-out was attempted.");
            return false;
        }
        return true;
    }

    private void completeLogin(String expectedEmail) {
        output.println("Opening Antigravity's official Google sign-in flow in your browser.");
        AntigravityGoogleSignIn.Result login = signIn.login();
        if (!login.succeeded()) {
            showLoginFailure(login.status());
            if (login.status() == AntigravityGoogleSignIn.Status.ACCOUNT_VERIFICATION_REQUIRED)
                clearRejectedSignInSession();
            return;
        }
        AntigravityAuthentication.Account result = authentication.checkAccount();
        if (result.status() != AntigravityAuthentication.Status.AUTHENTICATED) {
            output.println("[WARN] Sign-in finished, but Antigravity did not confirm an authenticated session.");
            return;
        }
        if (result.email() == null) {
            output.println("[WARN] Antigravity is signed in, but its status command did not expose an email address.");
            output.println("[WARN] The Google identity cannot be verified; no account was saved and desktop was not launched.");
            return;
        }
        verificationFailurePending = false;
        if (expectedEmail != null && !expectedEmail.equalsIgnoreCase(result.email())) {
            output.println("[WARN] Google authenticated a different account than the selected account.");
            output.println("[WARN] The account identity did not match; Antigravity Desktop was not launched.");
            return;
        }
        if (expectedEmail == null) {
            try {
                store.add(result.email());
                output.println("[OK] Saved the verified Google account.");
            } catch (IOException | IllegalArgumentException e) {
                output.println("[WARN] Google verified the account, but it could not be saved.");
            }
            return;
        }
        output.println("[OK] Verified the selected Google account.");
        launch(result.email());
    }

    private void clearRejectedSignInSession() {
        verificationFailurePending = true;
        AntigravityAuthentication.Account active = authentication.checkAccount();
        if (active.status() == AntigravityAuthentication.Status.NOT_AUTHENTICATED) {
            verificationFailurePending = false;
            return;
        }
        AntigravityGoogleSignIn.Result logout = signIn.logout();
        if (!logout.succeeded() || authentication.checkAccount().status() != AntigravityAuthentication.Status.NOT_AUTHENTICATED) {
            output.println("[WARN] Antigravity could not confirm sign-out after verification was required.");
            return;
        }
        verificationFailurePending = false;
    }

    private void showLoginFailure(AntigravityGoogleSignIn.Status status) {
        switch (status) {
            case ACCOUNT_VERIFICATION_REQUIRED -> {
                output.println("ANTIGRAVITY ACCOUNT VERIFICATION REQUIRED");
                output.println("Google requires additional verification before this account can access its Antigravity plan.");
                output.println("Complete verification in your browser, then try adding the account again.");
            }
            case BROWSER_ERROR -> output.println("[WARN] Could not open Antigravity's Google sign-in page in your browser.");
            case TIMEOUT -> output.println("[WARN] Antigravity Google sign-in timed out. Complete browser sign-in and try again.");
            case CLI_MISSING -> output.println("[WARN] Antigravity CLI is not installed.");
            case INTERRUPTED -> output.println("[WARN] Antigravity Google sign-in was interrupted.");
            case COMMAND_FAILED -> output.println("[WARN] Antigravity Google sign-in failed. Check the application log for details.");
            case SUCCEEDED -> { }
        }
    }

    private void launch(String verifiedEmail) {
        try {
            desktop.launch();
            output.println("[OK] Started Gemini Antigravity Desktop for the selected Google account.");
        } catch (Exception e) {
            output.println("[WARN] Antigravity Desktop could not be launched for the selected Google account.");
        }
    }

    private record View(List<String> accounts, AntigravityAuthentication.Account authentication, String storeError) { }
    @FunctionalInterface interface DesktopLaunch { void launch() throws IOException; }
}
