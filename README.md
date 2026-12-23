# AI User Manager

A Windows terminal app for checking AI account usage and opening the tools tied to each account. It supports OpenAI Codex and Gemini Antigravity.

## What it does

- Shows Codex account plans, usage limits, and reset times.
- Tracks Antigravity model quotas.
- Opens VS Code or Android Studio with a selected Codex profile.
- Manages Antigravity sign-in and opens Antigravity Desktop.

## Install

Download and run the Windows installer from [GitHub Releases](https://github.com/LomiGoo/ai-user-manager/releases). It includes Java, so you do not need to install Java separately.

## Run from source

You need Windows and Java 25. Then run:

```powershell
git clone https://github.com/LomiGoo/ai-user-manager.git
cd ai-user-manager
.\gradlew.bat run
```

Choose **1** for the usage tracker or **2** for the platform launcher. Use `--help` or `--version` to print app information.

## Codex profiles

Install the Codex CLI and sign in to each profile before using its account or usage data. The app finds profiles in `%USERPROFILE%\.codex` and folders named `.codex-*` directly under `%USERPROFILE%`.

To create and sign in to another profile, run this in PowerShell:

```powershell
$env:CODEX_HOME = "$env:USERPROFILE\.codex-work"
New-Item -ItemType Directory -Path $env:CODEX_HOME -Force | Out-Null
codex.cmd
```

Choose **Sign in with ChatGPT** in Codex. Repeat with a different folder name for each account. The manager discovers new profiles when it starts.

## Antigravity notes

Usage tracking and account checks use Google's `agy` CLI. If it is missing, the app tries to install Google's CLI. Quotas require CLI v1.5.22 or later.

Antigravity's CLI and desktop app share one active Google sign-in. You can save multiple account labels, but only one account can be active at a time. Google Cloud, Gemini Enterprise, and API-key usage may not appear.

See Google's [CLI installation guide](https://antigravity.google/docs/getting-started/?app=antigravity&tab=cli) and [usage command reference](https://antigravity.google/docs/cli/commands/usage/) for details.
