package local.codex.tracker.config;

import java.nio.file.Path;
import java.util.Objects;

/** Public, local alias and CODEX_HOME pair for one independently launched account. */
public record AccountConfiguration(String alias, Path codexHome) {
    public AccountConfiguration {
        Objects.requireNonNull(alias, "alias");
        Objects.requireNonNull(codexHome, "codexHome");
        alias = alias.codePoints().filter(c -> !Character.isISOControl(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString().strip();
        if (alias.length() > 80) alias = alias.substring(0, 80).stripTrailing();
        if (alias.isBlank()) {
            throw new IllegalArgumentException("Account alias must not be blank");
        }
        codexHome = codexHome.toAbsolutePath().normalize();
    }
}
