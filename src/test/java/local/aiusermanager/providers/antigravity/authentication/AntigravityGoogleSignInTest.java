package local.aiusermanager.providers.antigravity.authentication;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityGoogleSignInTest {
    @Test void delegatesOnlyOfficialLoginAndLogoutCommands() {
        List<List<String>> commands = new ArrayList<>();
        var service = new AntigravityGoogleSignIn(() -> List.of("agy.exe"), command -> {
            commands.add(command);
            return new AntigravityGoogleSignIn.CommandResult(0, "", false);
        });

        assertTrue(service.login().succeeded());
        assertTrue(service.logout().succeeded());
        assertEquals(List.of(List.of("agy.exe", "login"), List.of("agy.exe", "logout")), commands);
    }

    @Test void reportsMissingCliAndFailedCommands() {
        assertEquals(AntigravityGoogleSignIn.Status.CLI_MISSING,
                new AntigravityGoogleSignIn(() -> null, command -> fail("runner should not run")).login().status());
        assertEquals(AntigravityGoogleSignIn.Status.COMMAND_FAILED,
                new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                        new AntigravityGoogleSignIn.CommandResult(1, "authentication failed", false)).login().status());
    }

    @Test void distinguishesVerificationBrowserAndTimeoutFailures() {
        assertEquals(AntigravityGoogleSignIn.Status.ACCOUNT_VERIFICATION_REQUIRED,
                runFailure("Account verification is required for your personal Antigravity plan. Verify your account to continue."));
        assertEquals(AntigravityGoogleSignIn.Status.ACCOUNT_VERIFICATION_REQUIRED,
                runFailure("403 VALIDATION_REQUIRED"));
        assertEquals(AntigravityGoogleSignIn.Status.BROWSER_ERROR,
                runFailure("Failed to open browser: no default browser configured"));
        var timeout = new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(-1, "sign-in started", true));
        assertEquals(AntigravityGoogleSignIn.Status.TIMEOUT, timeout.login().status());
    }

    @Test void sanitizesUrlsAndCredentialValuesFromDiagnostics() {
        String diagnostic = AntigravityGoogleSignIn.sanitizeDiagnostic(
                "login failed https://accounts.google.com/o/oauth2/auth?code=abc123&state=xyz "
                        + "refresh_token=secret-value Bearer eyJhbGci.eyJzdWI.abc "
                        + "response={\"access_token\":\"json-secret\"} user=private.user@example.com");

        assertFalse(diagnostic.contains("https://"));
        assertFalse(diagnostic.contains("abc123"));
        assertFalse(diagnostic.contains("secret-value"));
        assertFalse(diagnostic.contains("eyJhbGci"));
        assertFalse(diagnostic.contains("json-secret"));
        assertFalse(diagnostic.contains("private.user@example.com"));
        assertTrue(diagnostic.contains("[redacted URL]"));
        assertTrue(diagnostic.contains("refresh_token=[redacted]"));
    }

    private AntigravityGoogleSignIn.Status runFailure(String output) {
        return new AntigravityGoogleSignIn(() -> List.of("agy"), command ->
                new AntigravityGoogleSignIn.CommandResult(1, output, false)).login().status();
    }
}
