package local.aiusermanager.cli.input;

import java.util.Scanner;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One scanner reader shared across menus so background work never blocks navigation. */
public final class MenuInput {
    private static final String END = "\u0000";
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
    private volatile boolean ended;

    public MenuInput(Scanner scanner) {
        Thread reader = new Thread(() -> {
            try {
                while (scanner.hasNextLine()) lines.put(scanner.nextLine());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                lines.offer(END);
            }
        }, "ai-user-manager-input");
        reader.setDaemon(true);
        reader.start();
    }

    public String readLine() {
        try {
            String line = lines.take();
            if (END.equals(line)) { ended = true; return null; }
            return line;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    public String poll(long timeout, TimeUnit unit) throws InterruptedException {
        String line = lines.poll(timeout, unit);
        if (END.equals(line)) { ended = true; return null; }
        return line;
    }

    public boolean hasEnded() { return ended; }
}
