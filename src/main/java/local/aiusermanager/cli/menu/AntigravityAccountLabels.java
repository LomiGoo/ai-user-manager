package local.aiusermanager.cli.menu;
import local.aiusermanager.cli.input.MenuInput;
import local.aiusermanager.cli.layout.*;
import local.aiusermanager.cli.formatter.*;

import java.util.List;

/** Converts internal saved identities to stable, ordinal-only UI labels. */
final class AntigravityAccountLabels {
    private AntigravityAccountLabels() { }

    static String forEmail(List<String> accounts, String email) {
        for (int i = 0; i < accounts.size(); i++) {
            if (accounts.get(i).equalsIgnoreCase(email)) return label(i);
        }
        return label(accounts.size());
    }

    static String label(int zeroBasedIndex) {
        return "Google Account " + (zeroBasedIndex + 1);
    }
}
