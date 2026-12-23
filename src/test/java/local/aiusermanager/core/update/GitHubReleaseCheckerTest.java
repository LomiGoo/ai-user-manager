package local.aiusermanager.core.update;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GitHubReleaseCheckerTest {
    @Test void networkFailureIsIgnored() {
        GitHubReleaseChecker checker = new GitHubReleaseChecker(URI.create("http://127.0.0.1:1/latest"));
        assertEquals(GitHubReleaseChecker.Status.UNAVAILABLE, checker.check("1.0.0").status());
    }

    @Test void successfulCheckDistinguishesCurrentFromNewerRelease() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/latest", exchange -> {
            byte[] body = "{\"tag_name\":\"v1.0.1\",\"html_url\":\"https://github.com/LomiGoo/ai-user-manager/releases/tag/v1.0.1\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/latest");
            GitHubReleaseChecker checker = new GitHubReleaseChecker(endpoint);
            assertEquals(GitHubReleaseChecker.Status.UP_TO_DATE, checker.check("1.0.1").status());
            GitHubReleaseChecker.CheckResult update = checker.check("1.0.0");
            assertEquals(GitHubReleaseChecker.Status.UPDATE_AVAILABLE, update.status());
            assertEquals("v1.0.1", update.update().orElseThrow().latestVersion());
        } finally {
            server.stop(0);
        }
    }
}
