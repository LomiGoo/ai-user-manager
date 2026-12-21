package local.codex.tracker;

import local.codex.tracker.cli.UserManagerCli;
import local.codex.tracker.config.AccountCatalog;
import local.codex.tracker.usage.MultiAccountManager;
import local.codex.tracker.update.GitHubReleaseChecker;

import java.util.Arrays;
import java.util.Scanner;
import java.util.Optional;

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
        try(MultiAccountManager manager=new MultiAccountManager(); Scanner scanner=new Scanner(System.in)) {
            Optional<GitHubReleaseChecker.Update> update = new GitHubReleaseChecker()
                    .check(Version.current());
            manager.synchronize(AccountCatalog.defaults());
            new UserManagerCli(manager,scanner,System.out,update).run();
        } catch(Exception e) {
            System.err.println("Could not start Codex User Manager: "+e.getMessage());
        }
    }
}
