package local.aiusermanager.app;

/** Final JVM-level safeguard after Main has closed all application-owned resources. */
final class ApplicationShutdown {
    private ApplicationShutdown() { }

    static void finishAfterCleanup() {
        System.out.flush();
        System.err.flush();
        Thread current = Thread.currentThread();
        boolean nonDaemonThreadRemains = Thread.getAllStackTraces().keySet().stream()
                .anyMatch(thread -> thread != current && thread.isAlive() && !thread.isDaemon());
        if (nonDaemonThreadRemains) System.exit(0);
    }
}
