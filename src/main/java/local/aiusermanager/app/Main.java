package local.aiusermanager.app;

import local.aiusermanager.cli.menu.UserManagerCli;
import local.aiusermanager.providers.codex.account.AccountCatalog;
import local.aiusermanager.providers.codex.account.MultiAccountManager;
import local.aiusermanager.core.update.GitHubReleaseChecker;
import org.fusesource.jansi.AnsiConsole;

import java.util.Arrays;
import java.util.Scanner;

public final class Main {
    private Main() { }
    public static void main(String[] args) {
        if(Arrays.asList(args).contains("--help")||Arrays.asList(args).contains("-h")) {
            System.out.println("AI USER MANAGER " + Version.current() + ": [1] Usage Tracker, [2] Platform Launcher, [0] Exit");
            return;
        }
        if(Arrays.asList(args).contains("--version")) {
            System.out.println("AI USER MANAGER " + Version.current());
            return;
        }
        // System.in is owned by the JVM/terminal. MenuInput reads it on a daemon thread,
        // so closing Scanner here could block while that thread waits for another line.
        Scanner scanner = new Scanner(System.in);
        AnsiConsole.systemInstall();
        try {
            try(MultiAccountManager manager=new MultiAccountManager()) {
                GitHubReleaseChecker.CheckResult releaseCheck = new GitHubReleaseChecker()
                        .check(Version.current());
                manager.synchronize(AccountCatalog.defaults());
                new UserManagerCli(manager,scanner,System.out,releaseCheck).run();
            } catch(Exception e) {
                System.err.println("Could not start AI User Manager: "+e.getMessage());
            }
        } finally {
            try {
                AnsiConsole.systemUninstall();
            } finally {
                ApplicationShutdown.finishAfterCleanup();
            }
        }
    }
}
