package local.aiusermanager.providers.antigravity.account;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Stores verified Google email labels only; Antigravity credentials stay with Antigravity. */
public final class AntigravityAccountStore {
    private final Path file;

    public AntigravityAccountStore() { this(defaultPath()); }
    public AntigravityAccountStore(Path file) { this.file = file.toAbsolutePath().normalize(); }

    public List<String> accounts() throws IOException {
        if (!Files.isRegularFile(file)) return List.of();
        List<String> accounts = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String email = line.strip();
            if (isEmail(email) && accounts.stream().noneMatch(value -> value.equalsIgnoreCase(email)))
                accounts.add(email);
        }
        return List.copyOf(accounts);
    }

    public void add(String email) throws IOException {
        if (!isEmail(email)) throw new IllegalArgumentException("A verified email address is required.");
        List<String> accounts = new ArrayList<>(accounts());
        if (accounts.stream().noneMatch(value -> value.equalsIgnoreCase(email))) accounts.add(email);
        write(accounts);
    }

    public void remove(String email) throws IOException {
        List<String> accounts = new ArrayList<>(accounts());
        accounts.removeIf(value -> value.equalsIgnoreCase(email));
        write(accounts);
    }

    private void write(List<String> accounts) throws IOException {
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        String contents = accounts.isEmpty() ? "" : String.join(System.lineSeparator(), accounts) + System.lineSeparator();
        Files.writeString(temporary, contents, StandardCharsets.UTF_8);
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean isEmail(String email) {
        return email != null && email.length() <= 254 && email.indexOf('@') > 0
                && email.indexOf('@') == email.lastIndexOf('@')
                && email.indexOf(' ') < 0 && email.indexOf('\t') < 0
                && email.codePoints().noneMatch(Character::isISOControl)
                && email.substring(email.indexOf('@') + 1).contains(".");
    }

    private static Path defaultPath() {
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) return Path.of(local, "CodexUserManager", "antigravity-accounts.txt");
        return Path.of(System.getProperty("user.home", "."), ".codex-user-manager", "antigravity-accounts.txt");
    }
}
