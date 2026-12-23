package local.aiusermanager.providers.codex.rpc;

public final class JsonRpcException extends Exception {
    public JsonRpcException(String message) { super(message); }
    public JsonRpcException(String message, Throwable cause) { super(message, cause); }
}
