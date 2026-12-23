package local.aiusermanager.providers.antigravity.installation;

import java.util.List;

/** Resolves the documented agy command without inspecting Antigravity state. */
public final class AntigravityExecutable {
    private AntigravityExecutable() { }
    public static List<String> command() {
        var path = AntigravityInstallation.detect().cliPath();
        return path == null ? null : List.of(path.toString());
    }
}
