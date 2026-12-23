package local.aiusermanager.providers.codex.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import local.aiusermanager.providers.codex.process.AppServerProcess;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** JSONL JSON-RPC transport bound to exactly one App Server process. */
public final class JsonRpcClient implements AutoCloseable {
    private final AppServerProcess process;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicLong nextId = new AtomicLong(1);
    private final Map<Long, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final Map<Long, String> pendingMethods = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "codex-rpc-timeouts");
        thread.setDaemon(true);
        return thread;
    });
    private volatile Consumer<JsonNode> messageListener = ignored -> { };
    private volatile Consumer<String> protocolErrorListener = ignored -> { };
    private volatile boolean closed;
    private final Thread readerThread;

    public JsonRpcClient(AppServerProcess process) {
        this.process = process;
        readerThread = new Thread(this::readMessages, "codex-" + process.alias().replace(' ', '-') + "-rpc");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    public void onMessage(Consumer<JsonNode> listener) { messageListener = listener; }
    public void onProtocolError(Consumer<String> listener) { protocolErrorListener = listener; }

    public CompletableFuture<JsonNode> requestAsync(String method, JsonNode params, Duration timeout) {
        if (closed) return CompletableFuture.failedFuture(new JsonRpcException("RPC client is closed for " + process.alias()));
        long id = nextId.getAndIncrement();
        ObjectNode request = mapper.createObjectNode();
        request.put("id", id);
        request.put("method", method);
        request.set("params", params == null ? mapper.createObjectNode() : params);
        CompletableFuture<JsonNode> response = new CompletableFuture<>();
        pending.put(id, response);
        pendingMethods.put(id, method);
        timer.schedule(() -> {
            CompletableFuture<JsonNode> expired = pending.remove(id);
            if (expired != null) {
                pendingMethods.remove(id);
                expired.completeExceptionally(new JsonRpcException("Request timeout for RPC method " + method));
            }
        }, timeout.toMillis(), TimeUnit.MILLISECONDS);
        try {
            process.writeLine(mapper.writeValueAsString(request));
        } catch (IOException e) {
            pending.remove(id);
            pendingMethods.remove(id);
            response.completeExceptionally(new JsonRpcException("Could not send request to " + process.alias(), e));
        }
        return response;
    }

    public JsonNode request(String method, JsonNode params, Duration timeout) throws JsonRpcException {
        try {
            return requestAsync(method, params, timeout).get(timeout.toMillis() + 250, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            Throwable cause = e instanceof java.util.concurrent.ExecutionException || e instanceof CompletionException ? e.getCause() : e;
            if (cause instanceof JsonRpcException rpcException) throw rpcException;
            throw new JsonRpcException("Request " + method + " failed for " + process.alias(), cause);
        }
    }

    public void notify(String method, JsonNode params) throws JsonRpcException {
        if (closed) throw new JsonRpcException("RPC client is closed for " + process.alias());
        ObjectNode notification = mapper.createObjectNode();
        notification.put("method", method);
        notification.set("params", params == null ? mapper.createObjectNode() : params);
        try { process.writeLine(mapper.writeValueAsString(notification)); }
        catch (IOException e) { throw new JsonRpcException("Could not send notification to " + process.alias(), e); }
    }

    private void readMessages() {
        while (!closed) {
            try {
                String line = process.pollStdout(100, TimeUnit.MILLISECONDS);
                if (line != null) accept(line);
                else if (!process.isAlive()) {
                    failPending("App Server terminated for " + process.alias());
                    return;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                failPending("RPC reader stopped for " + process.alias());
                return;
            }
        }
    }

    private void accept(String line) {
        final JsonNode message;
        try {
            message = mapper.readTree(line);
            if (message == null || !message.isObject()) throw new IOException("Expected a JSON object");
        } catch (Exception e) {
            protocolErrorListener.accept("Malformed JSON from " + process.alias());
            return;
        }
        JsonNode idNode = message.get("id");
        if (idNode != null) {
            if (!idNode.canConvertToLong() || message.has("method") || (message.has("result") == message.has("error"))) {
                protocolErrorListener.accept("Unexpected JSON-RPC response from " + process.alias());
                return;
            }
            CompletableFuture<JsonNode> response = pending.remove(idNode.asLong());
            String method = pendingMethods.remove(idNode.asLong());
            if (response == null) {
                protocolErrorListener.accept("Response had no matching request for " + process.alias());
            } else if (message.has("error")) {
                JsonNode error = message.path("error");
                JsonNode code = error.path("code");
                String reason = code.isNumber() && code.intValue() == -32601
                        ? "RPC method unsupported: "
                        : "RPC request failed (server error" + (code.isNumber() ? " code " + code.asText() : "") + "): ";
                // Server-provided messages are deliberately omitted: they are untrusted and may
                // contain account or request data. Method names and numeric error codes are safe.
                response.completeExceptionally(new JsonRpcException(reason + (method == null ? "request" : method)));
            } else {
                response.complete(message.get("result"));
            }
        } else if (message.has("method") && message.get("method").isTextual()) {
            messageListener.accept(message);
        } else {
            protocolErrorListener.accept("Unexpected JSON-RPC message from " + process.alias());
        }
    }

    private void failPending(String message) {
        pending.forEach((id, future) -> future.completeExceptionally(new JsonRpcException(message)));
        pending.clear();
        pendingMethods.clear();
    }

    @Override
    public void close() {
        closed = true;
        failPending("RPC client closed for " + process.alias());
        timer.shutdownNow();
        readerThread.interrupt();
    }
}
