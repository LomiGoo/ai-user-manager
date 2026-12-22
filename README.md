# Codex User Manager

A Windows terminal app for checking Codex usage across separate accounts and opening supported IDEs with a selected Codex profile.

## Features

- Finds Codex profiles in your Windows user folder, including `.codex` and `.codex-*` folders.
- Shows account plans, usage limits, reset times, and token usage in the terminal.
- Launches Visual Studio Code or Android Studio with the selected profile.
- Checks GitHub Releases for a newer version when the app starts.

## How it works

At startup, the app looks for `.codex` and `.codex-*` profile folders directly inside your Windows user folder. The usage tracker starts a Codex App Server for each discovered profile and asks it for account and usage data. The launcher starts a supported IDE with the chosen profile's `CODEX_HOME` set for that process.

## Set up a Codex account

To add a separate Codex profile on Windows:

1. Create a profile folder directly inside your Windows user folder. Its name must start with `.codex-` so the manager can find it. For example, create `.codex-worker2` under `C:\Users\<your-user>`.

   You can create it in File Explorer, then open PowerShell and set `CODEX_HOME`:

   ```powershell
   $env:CODEX_HOME = "$env:USERPROFILE\.codex-worker2"
   ```

   Or create the folder and set `CODEX_HOME` in PowerShell:

   ```powershell
   New-Item -ItemType Directory -Path "$env:USERPROFILE\.codex-worker2" -Force | Out-Null
   $env:CODEX_HOME = "$env:USERPROFILE\.codex-worker2"
   ```

2. Start Codex from that PowerShell window:

   ```powershell
   codex.cmd
   ```

3. In Codex, choose **Sign in with ChatGPT**, complete sign-in in your browser, and authorize the account you want to use for this profile.

4. Exit Codex and confirm that the account is signed in:

   ```powershell
   codex.cmd login status
   ```

The manager discovers profile folders directly inside your Windows user folder when it starts. Each profile needs to be signed in before its account and usage information can be displayed. Repeat these steps with a different `CODEX_HOME` folder for each additional account.

## Run from source

Requirements:

- Windows
- Java 25
- Codex installed and available to your Windows user

In PowerShell, clone the repository and start the app:

```powershell
git clone https://github.com/LomiGoo/codex-user-manager.git
cd codex-user-manager
.\gradlew.bat run
```

Choose **1** for the usage tracker or **2** for the Codex launcher. The launcher detects Visual Studio Code and Android Studio when installed. When starting an IDE, it sets `CODEX_HOME` for that IDE process to the selected profile.

## Install a Windows release

Download the installer from [GitHub Releases](https://github.com/LomiGoo/codex-user-manager/releases). The installer includes a Java runtime, so Java is not needed to run an installed release. Codex and at least one signed-in profile are still required for account features.
