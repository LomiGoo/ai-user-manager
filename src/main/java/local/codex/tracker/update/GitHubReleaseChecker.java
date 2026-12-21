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

    public Optional<Update> check(String installedVersion) {
        try {
            HttpRequest request = HttpRequest.newBuilder(releaseApi)
                    .timeout(Duration.ofMillis(1800))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "CODEX-USER-MANAGER")
                    .GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return Optional.empty();
            JsonNode json = JSON.readTree(response.body());
            if (json.path("draft").asBoolean(false) || json.path("prerelease").asBoolean(false)) return Optional.empty();
            String tag = json.path("tag_name").asText(null);
            String url = json.path("html_url").asText(null);
            if (tag == null || url == null) return Optional.empty();
            URI releaseUrl = URI.create(url);
            if (!"https".equalsIgnoreCase(releaseUrl.getScheme())
                    || !"github.com".equalsIgnoreCase(releaseUrl.getHost())) return Optional.empty();
            SemanticVersion latest = SemanticVersion.parse(tag);
            if (latest.compareTo(SemanticVersion.parse(installedVersion)) <= 0) return Optional.empty();
            return Optional.of(new Update(installedVersion, latest.toString(), releaseUrl));
        } catch (Exception ignored) {
            // An unavailable or malformed update service must never affect password-manager access.
            return Optional.empty();
        }
    }

    public record Update(String installedVersion, String latestVersion, URI releaseUrl) { }
}
