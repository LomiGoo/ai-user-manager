package local.codex.tracker.update;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubReleaseCheckerTest {
    @Test void networkFailureIsIgnored() {
        GitHubReleaseChecker checker = new GitHubReleaseChecker(URI.create("http://127.0.0.1:1/latest"));
        assertTrue(checker.check("1.0.0").isEmpty());
    }
}
