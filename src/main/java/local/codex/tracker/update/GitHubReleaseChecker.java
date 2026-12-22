package local.codex.tracker.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/** Best-effort check of the latest stable published GitHub release. */
public final class GitHubReleaseChecker {
    private static final URI RELEASE_API = URI.create("https://api.github.com/repos/LomiGoo/codex-user-manager/releases/latest");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client;
    private final URI releaseApi;

    public GitHubReleaseChecker() { this(RELEASE_API); }

    GitHubReleaseChecker(URI releaseApi) {
        this.releaseApi = releaseApi;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1200)).build();
    }

    public CheckResult check(String installedVersion) {
        try {
            HttpRequest request = HttpRequest.newBuilder(releaseApi)
                    .timeout(Duration.ofMillis(1800))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "CODEX-USER-MANAGER")
                    .GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return CheckResult.unavailable();
            JsonNode json = JSON.readTree(response.body());
            if (json.path("draft").asBoolean(false) || json.path("prerelease").asBoolean(false)) return CheckResult.unavailable();
            String tag = json.path("tag_name").asText(null);
            String url = json.path("html_url").asText(null);
            if (tag == null || url == null) return CheckResult.unavailable();
            URI releaseUrl = URI.create(url);
            if (!"https".equalsIgnoreCase(releaseUrl.getScheme())
                    || !"github.com".equalsIgnoreCase(releaseUrl.getHost())) return CheckResult.unavailable();
            SemanticVersion latest = SemanticVersion.parse(tag);
            if (latest.compareTo(SemanticVersion.parse(installedVersion)) <= 0) return CheckResult.upToDate();
            return CheckResult.updateAvailable(new Update(installedVersion, latest.toString(), releaseUrl));
        } catch (Exception ignored) {
            // An unavailable or malformed update service must never affect password-manager access.
            return CheckResult.unavailable();
        }
    }

    public enum Status { UP_TO_DATE, UPDATE_AVAILABLE, UNAVAILABLE }

    public record CheckResult(Status status, Optional<Update> update) {
        public CheckResult {
            if (status == null || update == null) throw new NullPointerException();
            if ((status == Status.UPDATE_AVAILABLE) != update.isPresent()) {
                throw new IllegalArgumentException("Only update-available results contain release details");
            }
        }

        public static CheckResult upToDate() { return new CheckResult(Status.UP_TO_DATE, Optional.empty()); }
        public static CheckResult unavailable() { return new CheckResult(Status.UNAVAILABLE, Optional.empty()); }
        public static CheckResult updateAvailable(Update update) {
            return new CheckResult(Status.UPDATE_AVAILABLE, Optional.of(update));
        }
    }

    public record Update(String installedVersion, String latestVersion, URI releaseUrl) { }
}
