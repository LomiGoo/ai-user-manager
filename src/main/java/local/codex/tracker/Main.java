package local.codex.tracker;

import local.codex.tracker.cli.UserManagerCli;
import local.codex.tracker.config.AccountCatalog;
import local.codex.tracker.usage.MultiAccountManager;
import local.codex.tracker.update.GitHubReleaseChecker;

import java.util.Arrays;
import java.util.Scanner;

public final class Main {
    private Main() { }
    public static void main(String[] args) {
        if(Arrays.asList(args).contains("--help")||Arrays.asList(args).contains("-h")) {
            System.out.println("CODEX USER MANAGER " + Version.current() + ": [1] Codex Usage Tracker, [2] Codex Launcher, [0] Exit");
            return;
        }
        if(Arrays.asList(args).contains("--version")) {
            System.out.println("CODEX USER MANAGER " + Version.current());
            return;
        }
        // System.in is owned by the JVM/terminal. MenuInput reads it on a daemon thread,
        // so closing Scanner here could block while that thread waits for another line.
        Scanner scanner = new Scanner(System.in);
        try(MultiAccountManager manager=new MultiAccountManager()) {
            GitHubReleaseChecker.CheckResult releaseCheck = new GitHubReleaseChecker()
                    .check(Version.current());
            manager.synchronize(AccountCatalog.defaults());
            new UserManagerCli(manager,scanner,System.out,releaseCheck).run();
        } catch(Exception e) {
            System.err.println("Could not start Codex User Manager: "+e.getMessage());
        } finally {
            ApplicationShutdown.finishAfterCleanup();
        }
    }
}
