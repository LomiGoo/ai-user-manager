package local.aiusermanager.providers.codex.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import local.aiusermanager.providers.codex.rpc.CodexAppServerClient;
import local.aiusermanager.providers.codex.rpc.JsonRpcException;
import local.aiusermanager.providers.codex.usage.UsageModels.*;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** Parses account RPC results independently from transport. */
public final class AccountUsageService {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private final CodexAppServerClient client;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<RateLimits> latestRateLimits = new AtomicReference<>();

    public AccountUsageService(CodexAppServerClient client) {
        this.client = client;
        client.rpc().onMessage(message -> {
            if (message.path("method").asText().equals("account/rateLimits/updated"))
                latestRateLimits.set(parseRateLimits(message.path("params")));
        });
    }
    public RateLimits latestRateLimits() { return latestRateLimits.get(); }

    public AccountInfo readAccount() throws JsonRpcException {
        JsonNode r = client.rpc().request("account/read", object("{\"refreshToken\":false}"), TIMEOUT);
        requireObject(r, "account/read");
        if (!r.has("account")) throw invalid("account/read", "account");
        JsonNode a = r.path("account");
        boolean auth = !a.isMissingNode() && !a.isNull();
        if (auth && !a.isObject()) throw invalid("account/read", "account object");
        if (auth && text(a, "type") == null) throw invalid("account/read", "account.type");
        // Identity and credential-source fields are not needed for tracking or account selection.
        return new AccountInfo(auth, text(a,"type"), text(a,"planType"), bool(r,"requiresOpenaiAuth"), Map.of());
    }
    public RateLimits readRateLimits() throws JsonRpcException {
        JsonNode response = client.rpc().request("account/rateLimits/read", mapper.createObjectNode(), TIMEOUT);
        requireObject(response, "account/rateLimits/read");
        if (!response.has("rateLimits")) throw invalid("account/rateLimits/read", "rateLimits");
        RateLimits result = parseRateLimits(response);
        latestRateLimits.set(result); return result;
    }
    public TokenUsage readTokenUsage() throws JsonRpcException {
        JsonNode r = client.rpc().request("account/usage/read", mapper.createObjectNode(), TIMEOUT);
        requireObject(r, "account/usage/read");
        if (!r.path("summary").isObject()) throw invalid("account/usage/read", "summary object");
        JsonNode s = r.path("summary");
        List<DailyUsage> buckets = null;
        JsonNode b = r.path("dailyUsageBuckets");
        if (b.isArray()) { buckets = new ArrayList<>(); for (JsonNode row : b) buckets.add(new DailyUsage(text(row,"startDate"), number(row,"tokens"))); }
        return new TokenUsage(number(s,"lifetimeTokens"), number(s,"peakDailyTokens"), number(s,"longestRunningTurnSec"), number(s,"currentStreakDays"), number(s,"longestStreakDays"), buckets);
    }
    public AccountSnapshot readAll() throws JsonRpcException { return new AccountSnapshot(readAccount(), readRateLimits(), readTokenUsage()); }

    private RateLimits parseRateLimits(JsonNode r) {
        Map<String,RateLimit> map = new LinkedHashMap<>();
        JsonNode byId = r.path("rateLimitsByLimitId");
        if (byId.isObject()) byId.fields().forEachRemaining(e -> map.put(e.getKey(), parseLimit(e.getValue())));
        return new RateLimits(r.hasNonNull("rateLimits") ? parseLimit(r.get("rateLimits")) : null, Map.copyOf(map));
    }
    private RateLimit parseLimit(JsonNode n) { return new RateLimit(text(n,"limitId"), text(n,"limitName"), window(n.path("primary")), window(n.path("secondary")), text(n,"rateLimitReachedType"), text(n,"planType")); }
    private Window window(JsonNode n) { return n.isObject() ? new Window(decimal(n,"usedPercent"), number(n,"windowDurationMins"), number(n,"resetsAt")) : null; }
    private String text(JsonNode n,String key) { return n.hasNonNull(key) && n.get(key).isValueNode() ? n.get(key).asText() : null; }
    private Long number(JsonNode n,String key) { return n.hasNonNull(key) && n.get(key).isNumber() ? n.get(key).longValue() : null; }
    private Double decimal(JsonNode n,String key) { return n.hasNonNull(key) && n.get(key).isNumber() ? n.get(key).doubleValue() : null; }
    private boolean bool(JsonNode n,String key) { return n.path(key).isBoolean() && n.path(key).asBoolean(); }
    private void requireObject(JsonNode node, String method) throws JsonRpcException {
        if (node == null || !node.isObject()) throw invalid(method, "object result");
    }
    private JsonRpcException invalid(String method, String field) {
        return new JsonRpcException("Invalid response from " + method + ": missing or invalid " + field);
    }
    private JsonNode object(String json) throws JsonRpcException { try { return mapper.readTree(json); } catch (Exception e) { throw new JsonRpcException("Could not construct account request", e); } }
}
