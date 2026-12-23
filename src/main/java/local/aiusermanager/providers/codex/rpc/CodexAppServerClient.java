package local.aiusermanager.providers.codex.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import local.aiusermanager.providers.codex.process.AppServerProcess;

import java.time.Duration;

/** Initialization state and RPC client for one account process. */
public final class CodexAppServerClient implements AutoCloseable {
    public enum InitializationStatus { NOT_INITIALIZED, INITIALIZING, INITIALIZED, FAILED }

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);
    private final JsonRpcClient rpc;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile InitializationStatus status = InitializationStatus.NOT_INITIALIZED;

    public CodexAppServerClient(AppServerProcess process) { rpc = new JsonRpcClient(process); }
    public InitializationStatus status() { return status; }
    public JsonRpcClient rpc() { return rpc; }

    public synchronized void initialize() throws JsonRpcException {
        if (status == InitializationStatus.INITIALIZED) return;
        status = InitializationStatus.INITIALIZING;
        try {
            JsonNode params = mapper.readTree("{\"clientInfo\":{\"name\":\"codex_usage_tracker\",\"title\":\"Codex Usage Tracker\",\"version\":\"0.1.0\"}}");
            rpc.request("initialize", params, DEFAULT_TIMEOUT);
            rpc.notify("initialized", mapper.createObjectNode());
            status = InitializationStatus.INITIALIZED;
        } catch (Exception e) {
            status = InitializationStatus.FAILED;
            if (e instanceof JsonRpcException rpcException) throw rpcException;
            throw new JsonRpcException("Initialization failed", e);
        }
    }

    @Override public void close() { rpc.close(); }
}
