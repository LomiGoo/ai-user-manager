package local.codex.tracker.process;

import local.codex.tracker.config.AccountConfiguration;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Owns one App Server process and continuously drains its independent output streams. */
public final class AppServerProcess implements AutoCloseable {
    private final AccountConfiguration account;
    private final Process process;
    private final BufferedWriter input;
    private final BlockingQueue<String> stdoutLines = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> stderrLines = new LinkedBlockingQueue<>();
    private final Thread stdoutReader;
    private final Thread stderrReader;
    private final Thread lifecycleMonitor;
    private volatile Integer exitCode;

    AppServerProcess(AccountConfiguration account, Process process) {
        this.account = account;
        this.process = process;
        this.input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        stdoutReader = reader("stdout", process.getInputStream(), stdoutLines);
        stderrReader = reader("stderr", process.getErrorStream(), stderrLines);
        lifecycleMonitor = new Thread(() -> {
            try {
                int code = process.waitFor();
                exitCode = code;
                if (!isClosing) System.err.println("App Server for " + account.alias() + " terminated unexpectedly (exit " + code + ").");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "codex-" + account.alias().replace(' ', '-') + "-lifecycle");
        lifecycleMonitor.setDaemon(true);
        lifecycleMonitor.start();
    }

    private volatile boolean isClosing;

    private Thread reader(String streamName, java.io.InputStream stream, BlockingQueue<String> lines) {
        Thread thread = new Thread(() -> {
            try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) lines.offer(line);
            } catch (IOException e) {
                if (!isClosing) System.err.println("Could not read " + streamName + " for " + account.alias() + ".");
            }
        }, "codex-" + account.alias().replace(' ', '-') + "-" + streamName);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    public String alias() { return account.alias(); }
    public boolean isAlive() { return process.isAlive(); }
    public Integer exitCode() { return exitCode; }

    /** Writes one UTF-8 line to this process. RPC formatting belongs to Stage 3. */
    public synchronized void writeLine(String line) throws IOException {
        if (!process.isAlive()) throw new IOException("App Server for " + account.alias() + " is not running.");
        input.write(line);
        input.newLine();
        input.flush();
    }

    public String pollStdout(long timeout, TimeUnit unit) throws InterruptedException {
        return stdoutLines.poll(timeout, unit);
    }

    public String pollStderr(long timeout, TimeUnit unit) throws InterruptedException {
        return stderrLines.poll(timeout, unit);
    }

    @Override
    public void close() {
        isClosing = true;
        try { input.close(); } catch (IOException ignored) { }
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroy();
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly();
            }
            stdoutReader.join(1000);
            stderrReader.join(1000);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
