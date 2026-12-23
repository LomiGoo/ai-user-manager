package local.aiusermanager.providers.antigravity.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AntigravityAccountStoreTest {
    @TempDir Path temp;

    @Test void storesOnlyDeduplicatedEmailLabelsAndRemovesThem() throws Exception {
        var store = new AntigravityAccountStore(temp.resolve("settings/antigravity-accounts.txt"));
        store.add("first@example.com");
        store.add("FIRST@example.com");
        store.add("second@example.com");
        assertEquals(java.util.List.of("first@example.com", "second@example.com"), store.accounts());
        store.remove("FIRST@example.com");
        assertEquals(java.util.List.of("second@example.com"), store.accounts());
        assertEquals("second@example.com" + System.lineSeparator(),
                java.nio.file.Files.readString(temp.resolve("settings/antigravity-accounts.txt")));
    }

    @Test void rejectsValuesThatAreNotEmailLabels() {
        var store = new AntigravityAccountStore(temp.resolve("accounts.txt"));
        assertThrows(IllegalArgumentException.class, () -> store.add("access_token=secret"));
    }
}
