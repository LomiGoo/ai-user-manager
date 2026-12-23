# AI User Manager

A Windows terminal application for managing AI provider accounts, tracking usage, and launching supported tools. Initial providers are OpenAI Codex and Google Gemini Antigravity.

## Features

- Finds Codex profiles in your Windows user folder, including `.codex` and `.codex-*` folders.
- Shows account plans, usage limits, reset times, and token usage in the terminal.
- Launches Visual Studio Code or Android Studio with the selected profile.
- Reads Gemini Antigravity model quotas through the official `agy usage --json` command.
- Manages Antigravity's shared Google sign-in through the official `agy login` and `agy logout` commands.
- Launches Antigravity Desktop only after the selected Google identity is verified by `agy login --status`.
- Checks GitHub Releases for a newer version when the app starts.

## How it works

At startup, the app looks for `.codex` and `.codex-*` profile folders directly inside your Windows user folder. The usage tracker starts a Codex App Server for each discovered profile and asks it for account and usage data. The launcher starts a supported IDE with the chosen profile's `CODEX_HOME` set for that process.

The manager detects the Antigravity desktop app separately from the `agy` CLI. The desktop app's Settings > Usage page displays plan details, per-model quota, reset times, and AI credits; its Account profile card provides account controls. Google documents no machine-readable interface for extracting those desktop UI values. On startup, Refresh All, and once per minute while the combined usage tracker is open, the manager checks the identity reported by `agy login --status`. If that supported status command verifies an email not already saved, the manager registers it automatically and retrieves quota through `agy usage --json`. Google documents one shared authenticated Antigravity session, so these commands discover and retrieve usage for the active account only; they cannot enumerate other accounts in the desktop app or Windows Credential Manager. Saved accounts remain listed when signed out or when authentication is unavailable, and their historical usage is retained. The manager does not inspect desktop application data or credential storage. Plan information remains labeled unavailable unless a supported machine-readable source is available.

Automated account status and quota checks use Google's documented `agy login --status` and `agy usage --json` commands. Usage requires Antigravity CLI v1.5.22 or later. When `agy` is missing, the tracker runs Google's official Windows PowerShell installer and verifies the result with `agy --version`. It locates the documented `%LOCALAPPDATA%\agy\bin` install location even when that directory is absent from the current PATH. If automatic installation fails, the tracker shows Google's manual command. Quotas are displayed independently for each model group and limit bucket; the app does not combine separate windows. See Google's [Antigravity CLI installation guide](https://antigravity.google/docs/getting-started/?app=antigravity&tab=cli) and [usage command reference](https://antigravity.google/docs/cli/commands/usage/) for details.

Google documents a unified authentication system across the desktop app and CLI, with `agy login`, `agy login --status`, and `agy logout` as supported sign-in, status, and sign-out commands. The account launcher and usage tracker keep a local list of email addresses verified by the status command; neither saves passwords, OAuth tokens, or copies of Antigravity authentication state. Antigravity has one shared active session, so selecting a different saved email signs out through `agy logout`, starts the official browser OAuth flow with `agy login`, then checks the authenticated email again. Google account choice remains in Google's browser flow; if the resulting identity differs from the selected email or the CLI does not report an email, the manager explains that and does not launch the desktop app as a verified account. Google documents the browser redirect back to Antigravity but does not publish a callback URI for the primary Google account sign-in. The `https://antigravity.google/oauth-callback` URI in Google's docs is for OAuth to external MCP servers, and `antigravity://` links documented for plugins are navigation links. This manager delegates account OAuth callback handling to `agy`. See Google's [authentication guide](https://antigravity.google/docs/install/?tab=cli), [CLI command reference](https://antigravity.google/docs/cli/reference/), [MCP OAuth guide](https://antigravity.google/docs/build-mcp-servers/), and [plugin deep-link guide](https://antigravity.google/docs/build-plugins/).

Quota visibility depends on authentication and billing type; Google Cloud and Gemini Enterprise accounts may not expose per-model quota, and API-key usage is not included in `agy usage`.

The manager detects the desktop executable in common per-user and system-wide Windows install directories. It detects the CLI in `%LOCALAPPDATA%\agy\bin` and on `PATH`. Detection is independent, so the UI reports each installation separately and shows a path when found. Manually extracted desktop builds in arbitrary folders are not discovered automatically.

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

Choose **1** for the usage tracker or **2** for the platform launcher. The usage tracker opens a platform selector for Codex or Gemini Antigravity. The Codex launcher detects Visual Studio Code and Android Studio when installed. When starting an IDE, it sets `CODEX_HOME` for that IDE process to the selected profile. The platform launcher opens the Antigravity account menu, where you can manage verified email labels and launch the desktop app. Multiple labels can be saved, but Antigravity supports one active account session at a time.

## Install a Windows release

Download the installer from [GitHub Releases](https://github.com/LomiGoo/codex-user-manager/releases). The installer includes a Java runtime, so Java is not needed to run an installed release. Codex and at least one signed-in profile are still required for account features.
