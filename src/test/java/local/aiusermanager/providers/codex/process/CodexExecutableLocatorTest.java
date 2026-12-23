package local.aiusermanager.providers.codex.process;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CodexExecutableLocatorTest {
    @TempDir Path temp;

    @Test void resolvesCodexScriptAndNodeWithoutUsingCmdShimOrUntrustedPath() throws Exception {
        Path appData = Files.createDirectory(temp.resolve("user data"));
        Path programFiles = Files.createDirectory(temp.resolve("program files"));
        Path script = appData.resolve("npm/node_modules/@openai/codex/bin/codex.js");
        Files.createDirectories(script.getParent());
        Files.createFile(script);
        Path node = Files.createDirectories(programFiles.resolve("nodejs")).resolve("node.exe");
        Files.createFile(node);
        Path untrusted = Files.createDirectory(temp.resolve("untrusted"));
        Files.createFile(untrusted.resolve("node.exe"));

        var runtime = new CodexExecutableLocator().locate(Map.of(
                "USERPROFILE", temp.resolve("profile").toString(), "APPDATA", appData.toString(),
                "ProgramFiles", programFiles.toString(), "PATH", untrusted.toString()));

        assertEquals(List.of(node.toRealPath().toString(), script.toRealPath().toString()), runtime.commandPrefix());
    }

    @Test void rejectsCodexScriptOutsideCurrentUserNpmRoot() throws Exception {
        Path appData = Files.createDirectory(temp.resolve("user data"));
        Files.createDirectories(appData.resolve("npm/node_modules/@openai/codex/bin"));
        Path external = Files.createDirectory(temp.resolve("external"));
        Files.createFile(external.resolve("codex.js"));
        Files.createSymbolicLink(appData.resolve("npm/node_modules/@openai/codex/bin/codex.js"), external.resolve("codex.js"));
        Path programFiles = Files.createDirectory(temp.resolve("program files"));
        Files.createFile(Files.createDirectories(programFiles.resolve("nodejs")).resolve("node.exe"));

        assertThrows(java.io.IOException.class, () -> new CodexExecutableLocator().locate(Map.of(
                "USERPROFILE", temp.resolve("profile").toString(), "APPDATA", appData.toString(), "ProgramFiles", programFiles.toString())));
    }

    @Test void prefersNativeCodexExecutableInsideCurrentUsersVsCodeExtensionDirectory() throws Exception {
        Path profile = Files.createDirectory(temp.resolve("profile"));
        Path executable = profile.resolve(".vscode/extensions/openai.chatgpt-test/bin/windows-x86_64/codex.exe");
        Files.createDirectories(executable.getParent());
        Files.createFile(executable);

        var runtime = new CodexExecutableLocator().locate(Map.of("USERPROFILE", profile.toString()));

        assertEquals(List.of(executable.toRealPath().toString()), runtime.commandPrefix());
    }
}
