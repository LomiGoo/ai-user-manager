package local.aiusermanager.providers.codex.account;

import local.aiusermanager.providers.codex.account.AccountConfiguration;
import local.aiusermanager.providers.codex.usage.AccountUsageService;
import local.aiusermanager.providers.codex.process.AppServerProcess;
import local.aiusermanager.providers.codex.rpc.CodexAppServerClient;
import local.aiusermanager.providers.codex.rpc.JsonRpcException;
import local.aiusermanager.providers.codex.usage.UsageModels.*;

import java.util.UUID;
import java.io.IOException;

/** Owns all process, RPC, and usage state for one configured account. */
public final class AccountSession implements AutoCloseable {
    public record Snapshot(AccountInfo account, RateLimits rateLimits, TokenUsage tokenUsage,
                           String accountError, String rateLimitsError, String tokenUsageError) { }

    private final String id = UUID.randomUUID().toString();
    private final AccountConfiguration configuration;
    private volatile AppServerProcess process;
    private volatile CodexAppServerClient client;
    private volatile AccountUsageService usage;
    private volatile boolean initializing = true;
    private volatile boolean closed;
    private volatile String initializationError;
    private volatile Snapshot snapshot = new Snapshot(null, null, null, null, null, null);

    AccountSession(AccountConfiguration configuration) {
        this.configuration = configuration;
    }

    void connect(AppServerProcess startedProcess) {
        CodexAppServerClient startingClient;
        synchronized (this) {
            if (closed) { startedProcess.close(); initializing = false; return; }
            process = startedProcess;
            startingClient = new CodexAppServerClient(startedProcess);
            client = startingClient;
            usage = new AccountUsageService(startingClient);
        }
        try { startingClient.initialize(); }
        catch (JsonRpcException e) { initializationError = e.getMessage(); }
        finally { initializing = false; }
    }
    void markProcessFailure(IOException error) { initializationError = error.getMessage(); initializing = false; }

    /** Reads each endpoint independently; failure preserves successful values and records only that endpoint error. */
    public synchronized Snapshot refresh() {
        AccountInfo account = snapshot.account(); RateLimits limits = snapshot.rateLimits(); TokenUsage tokens = snapshot.tokenUsage();
        String ae = null, le = null, te = null;
        if (usage == null || !isInitialized()) {
            String error = initializing ? "Account is still starting." : initializationError == null ? "Account is unavailable." : initializationError;
            return snapshot = new Snapshot(account, limits, tokens, error, error, error);
        }
        try { account = usage.readAccount(); } catch (JsonRpcException e) { ae = e.getMessage(); }
        try { limits = usage.readRateLimits(); } catch (JsonRpcException e) { le = e.getMessage(); }
        try { tokens = usage.readTokenUsage(); } catch (JsonRpcException e) { te = e.getMessage(); }
        RateLimits notification = usage.latestRateLimits();
        if (notification != null) limits = notification;
        return snapshot = new Snapshot(account, limits, tokens, ae, le, te);
    }

    /** Reads only account identity data for launcher menus and preserves cached usage data. */
    public synchronized AccountInfo refreshAccountInfo() throws JsonRpcException {
        if (usage == null || !isInitialized()) return null;
        AccountInfo account = usage.readAccount();
        Snapshot current = snapshot;
        snapshot = new Snapshot(account, current.rateLimits(), current.tokenUsage(), null,
                current.rateLimitsError(), current.tokenUsageError());
        return account;
    }

    public String id() { return id; }
    public String alias() { return configuration.alias(); }
    public AccountConfiguration configuration() { return configuration; }
    public boolean isProcessAlive() { return process != null && process.isAlive(); }
    public boolean isInitializing() { return initializing; }
    public boolean isInitialized() { return client != null && client.status() == CodexAppServerClient.InitializationStatus.INITIALIZED; }
    public String initializationError() { return initializationError; }
    public Snapshot snapshot() {
        RateLimits update = usage == null ? null : usage.latestRateLimits();
        Snapshot current = snapshot;
        return update == null || update == current.rateLimits() ? current
                : new Snapshot(current.account(), update, current.tokenUsage(), current.accountError(), current.rateLimitsError(), current.tokenUsageError());
    }

    @Override public void close() {
        CodexAppServerClient currentClient;
        AppServerProcess currentProcess;
        synchronized (this) {
            closed = true;
            initializing = false;
            currentClient = client;
            currentProcess = process;
        }
        if (currentClient != null) currentClient.close();
        if (currentProcess != null) currentProcess.close();
    }
}
