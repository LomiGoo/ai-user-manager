package local.aiusermanager.providers.codex.account;

import local.aiusermanager.providers.codex.account.AccountConfiguration;
import local.aiusermanager.providers.codex.process.AppServerProcess;
import local.aiusermanager.providers.codex.process.AppServerProcessManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Manages separate sessions keyed by locally generated account IDs and addressed by aliases. */
public final class MultiAccountManager implements AutoCloseable {
    private final AppServerProcessManager processes;
    private final ExecutorService startupWorkers = Executors.newFixedThreadPool(4, task -> {
        Thread thread = new Thread(task, "codex-account-startup");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, AccountSession> byId = new LinkedHashMap<>();
    private final Map<String, String> idByAlias = new LinkedHashMap<>();
    private final Set<String> startRequested = new HashSet<>();

    public MultiAccountManager() { processes = new AppServerProcessManager(); }
    public MultiAccountManager(AppServerProcessManager processes) { this.processes = processes; }

    public synchronized AccountSession add(AccountConfiguration configuration) {
        AccountSession session = register(configuration);
        start(session);
        return session;
    }

    /** Registers an account without starting its App Server process. */
    public synchronized AccountSession register(AccountConfiguration configuration) {
        if (idByAlias.containsKey(configuration.alias())) throw new IllegalArgumentException("Account alias already configured: " + configuration.alias());
        AccountSession session = new AccountSession(configuration);
        byId.put(session.id(), session); idByAlias.put(configuration.alias(), session.id());
        return session;
    }

    /** Starts a registered account once, on demand. */
    public synchronized void start(AccountSession session) {
        if (byId.get(session.id()) != session || !startRequested.add(session.id())) return;
        startupWorkers.execute(() -> {
            try { session.connect(processes.start(session.configuration())); }
            catch (IOException e) { session.markProcessFailure(e); }
        });
    }

    /** Starts each configured account independently; a start or initialization failure does not stop other accounts. */
    public synchronized List<AccountSession> addAll(List<AccountConfiguration> configurations) {
        List<AccountSession> added = new ArrayList<>();
        for (AccountConfiguration config : configurations) {
            added.add(add(config));
        }
        return List.copyOf(added);
    }

    /** Reconciles active sessions with the latest discovery result. */
    public synchronized List<AccountSession> synchronize(List<AccountConfiguration> configurations) {
        Map<String, AccountConfiguration> desired = new LinkedHashMap<>();
        Set<java.nio.file.Path> homes = new HashSet<>();
        for (AccountConfiguration configuration : configurations) {
            if (homes.add(configuration.codexHome())) desired.putIfAbsent(configuration.alias().toLowerCase(java.util.Locale.ROOT), configuration);
        }
        for (AccountSession session : List.copyOf(byId.values())) {
            AccountConfiguration current = desired.get(session.alias().toLowerCase(java.util.Locale.ROOT));
            if (current == null || !current.codexHome().equals(session.configuration().codexHome())) remove(session.alias());
        }
        for (AccountConfiguration configuration : desired.values()) {
            if (byAlias(configuration.alias()) == null) register(configuration);
        }
        return accounts();
    }

    public synchronized AccountSession byAlias(String alias) { String id = idByAlias.get(alias); return id == null ? null : byId.get(id); }
    public synchronized List<AccountSession> accounts() { return List.copyOf(byId.values()); }
    public synchronized boolean remove(String alias) {
        String id = idByAlias.remove(alias); if (id == null) return false;
        AccountSession session = byId.remove(id); startRequested.remove(id); session.close(); return true;
    }
    @Override public synchronized void close() {
        byId.values().forEach(AccountSession::close);
        byId.clear(); idByAlias.clear(); startRequested.clear();
        startupWorkers.shutdownNow();
        try {
            startupWorkers.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        processes.close();
    }
}
