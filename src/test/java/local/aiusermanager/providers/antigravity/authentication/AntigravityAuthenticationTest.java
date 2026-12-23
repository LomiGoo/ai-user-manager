package local.aiusermanager.providers.antigravity.authentication;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityAuthenticationTest {
    @Test void readsEmailOnlyFromDocumentedStatusCommandOutput() {
        var result = new AntigravityAuthentication((command, timeout) -> {
            assertEquals(List.of("agy", "login", "--status"), command);
            assertEquals(Duration.ofSeconds(10), timeout);
            return new AntigravityAuthentication.CommandResult(0, "Signed in as person@example.com (Google OAuth).", "", false);
        }, () -> List.of("agy")).checkAccount();
        assertEquals(AntigravityAuthentication.Status.AUTHENTICATED, result.status());
        assertEquals("person@example.com", result.email());
    }

    @Test void mapsDocumentedExitCodesAndUnavailableCases() {
        assertEquals(AntigravityAuthentication.Status.NOT_AUTHENTICATED,
                authentication(1, false).check());
        assertEquals(AntigravityAuthentication.Status.EXPIRED,
                new AntigravityAuthentication((command, timeout) ->
                        new AntigravityAuthentication.CommandResult(1, "Authentication expired", "", false),
                        () -> List.of("agy")).check());
        assertEquals(AntigravityAuthentication.Status.TIMEOUT,
                authentication(-1, true).check());
        assertEquals(AntigravityAuthentication.Status.CLI_MISSING,
                new AntigravityAuthentication((command, timeout) -> fail("runner should not run"), () -> null).check());
        AntigravityAuthentication.CommandRunner failed = (command, timeout) -> { throw new IOException("failed"); };
        assertEquals(AntigravityAuthentication.Status.COMMAND_FAILED,
                new AntigravityAuthentication(failed, () -> List.of("agy")).check());
    }

    private AntigravityAuthentication authentication(int exitCode, boolean timeout) {
        return new AntigravityAuthentication((command, duration) ->
                new AntigravityAuthentication.CommandResult(exitCode, "", "", timeout), () -> List.of("agy"));
    }
}
