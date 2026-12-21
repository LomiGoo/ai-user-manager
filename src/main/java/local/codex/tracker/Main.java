package local.codex.tracker;

import local.codex.tracker.cli.UserManagerCli;
import local.codex.tracker.config.AccountCatalog;
import local.codex.tracker.usage.MultiAccountManager;

import java.util.Arrays;
import java.util.Scanner;

public final class Main {
    private Main() { }
    public static void main(String[] args) {
        if(Arrays.asList(args).contains("--help")||Arrays.asList(args).contains("-h")) {
            System.out.println("CODEX USER MANAGER: [1] Codex Usage Tracker, [2] Codex Launcher, [0] Exit");
            return;
        }
        try(MultiAccountManager manager=new MultiAccountManager(); Scanner scanner=new Scanner(System.in)) {
            manager.synchronize(AccountCatalog.defaults());
            new UserManagerCli(manager,scanner,System.out).run();
        } catch(Exception e) {
            System.err.println("Could not start Codex User Manager: "+e.getMessage());
        }
    }
}
