# Tanager

<img src="docs/brand/tanager-logo.svg" width="96" height="96" alt="Tanager logo">

**English** | [한국어](README.ko.md)

[![CI](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/release-v0.5.0-blue)](https://github.com/jjjuuuun/tanager/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A desktop terminal manager for Windows. Split **WSL**, **Windows PowerShell 5.1** and **cmd** terminals in one window like tmux, and keep every directory you have worked in as a **folder tree** — so after a reboot you know exactly where you left off.

> [!NOTE]
> **Latest release: v0.5.0 — restore, tabs and settings.** Tabs, splits and each pane's last directory come back after a restart, settings apply as soon as you save them, the theme follows Windows and the status bar shows CPU, memory and disk. It also previews the toolkit panel and your past Claude Code conversations, which are completed in **v1.0.0** (planned). See the [roadmap](#roadmap).

## Why Tanager?

If you run Claude Code (or any long-lived shell work) inside WSL, a reboot wipes out where you were: which project, which subfolder, which shell. Tanager remembers every working directory per environment, shows them as a tree on the left, and reopens your layout with each pane back in its last directory.

## Features

| Feature | Status |
|---|---|
| WSL distros, Windows PowerShell 5.1 and cmd in one window (auto-detected) | v0.2.0 |
| Soft, eye-friendly theme (rounded corners, short transitions), Korean-ready terminal font (D2Coding) | v0.2.0 |
| Folder → session tree of every directory you visited, per environment; pin, alias, search | v0.3.0 |
| tmux-style splits — split, resize, move, swap, zoom, close — **with keyboard and mouse** | v0.4.0 |
| Restore tabs, splits and each pane's last directory after a restart | v0.5.0 |
| Tabs in the title bar; settings that apply on save, custom key bindings, tmux-style prefix mode | v0.5.0 |
| System / dark / light theme, status bar with CPU, memory and disk (including the WSL VM) | v0.5.0 |
| Toolkit panel: Claude Code skills, subagents, `CLAUDE.md`, MCP servers, hooks and permissions available in the selected folder | v0.5.0 (preview), v1.0.0 |
| Past Claude Code conversations under each folder in the sidebar, resumed with `claude --resume` | v0.5.0 (preview), v1.0.0 |
| macOS | v1.1.0 |

PowerShell 7 (`pwsh`) and custom shell profiles are intentionally out of scope.

## Install

**Requirements:** Windows 10 or 11 (x64; tested on Windows 11). No Java installation needed — a trimmed Java runtime is bundled.

Download one of these from the [latest release](https://github.com/jjjuuuun/tanager/releases). Neither needs administrator rights.

- **Installer** `Tanager-<version>-windows-x64.msi` — installs for the current user into `%LOCALAPPDATA%\Tanager` and adds **Tanager** to the Start menu. To uninstall, remove Tanager in **Settings → Apps**.
- **Zip** `Tanager-<version>-windows-x64.zip` — unzip it anywhere and run `Tanager\Tanager.exe`. To uninstall, delete the folder.

The executable is not code-signed yet, so Windows SmartScreen may warn you. Choose **More info → Run anyway**.

Releases after v0.4.0 also include `SHA256SUMS.txt`, the SHA-256 checksums of the files. To check that a download matches the release, run `Get-FileHash <file> -Algorithm SHA256` in PowerShell and compare the hash with the line for that file (letter case does not matter), or run `sha256sum -c SHA256SUMS.txt` in the download folder (WSL or Git Bash).

## Usage

### What works in v0.5.0

1. Launch `Tanager.exe`. The first time, Tanager lists the shells it found on this PC — your WSL distros, Windows PowerShell 5.1 and cmd. Pick one with the arrow keys and <kbd>Enter</kbd> (or <kbd>1</kbd>–<kbd>9</kbd>).
2. After that, Tanager **reopens your last workspace**: tabs, splits, each pane's shell and last directory, the focused pane and the window position. Each pane starts a new shell in its last directory (running programs are not restored). A directory that no longer exists opens in the home directory with a notice in the pane header.
3. The shell runs in a full terminal (ConPTY). Korean text and IME input work thanks to the bundled D2Coding font.
4. As you `cd`, the pane header and the status bar show where the shell is, and the folder appears in the **sidebar** under its environment ("WSL · Ubuntu", "Windows"). Running sessions hang under the folder they are in. Folders that no longer exist are greyed out.
5. Split the window with the keys below or the pane header buttons. Drag the dividers to resize, and drag a pane by its header (≡) onto another pane to move or swap it.
6. **Tabs** live in the title bar. <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> or **+** opens one. Double-click a tab to rename it, drag tabs to reorder them, and drag a pane's header onto a tab (or onto **+**) to move the pane there.
7. In the sidebar:
   - Double-click a folder, press <kbd>Enter</kbd> or drag it onto a pane to open it in a new pane (drop it in the centre of a pane for a new tab). Right-click it for **Open here ▸ Right / Below** and **Open with another profile ▸** — WSL and Windows paths are translated (`/mnt/c/work` ↔ `C:\work`).
   - Click a session to jump to its pane. Its menu can also restart or close it.
   - <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> or the search box in the title bar searches the tree, and <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>E</kbd> shows or hides the sidebar.
   - The folder menu (right-click, the menu key or <kbd>Shift</kbd>+<kbd>F10</kbd>) also copies the path, pins, sets an alias, hides or deletes from history.
8. The **status bar** shows CPU, memory, disk, WSL VM memory and the distro's `/` disk. Items turn to the warning colour above their threshold. Click one to open Task Manager or Disk Cleanup, and right-click to turn items off. WSL values are read only while that distro is running, so a stopped WSL VM is never woken up.
9. When a shell exits, its pane shows the exit code. <kbd>Enter</kbd> restarts it in the last directory it reported, <kbd>Tab</kbd> picks another shell and <kbd>Esc</kbd> closes the pane.

The theme follows the Windows light / dark mode. The interface is in English, or in Korean when the Windows display language is Korean. History and the workspace are saved to `%APPDATA%\Tanager\state.json` within a second of every change.

### Preview: toolkit and Claude Code conversations

These parts of v1.0.0 are already included, ahead of its stabilisation work. They only read files and never change your Claude Code settings.

- **Toolkit panel** (right side, <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd>): select a folder or a session, or `cd` in the focused pane, to see the Claude Code skills and commands, subagents, memory (`CLAUDE.md`, rules), MCP servers, hooks and permissions that apply there. Items from the project and its parent folders, your user settings and managed settings are badged, and shadowed items are greyed out. WSL panes read the distro's own `~/.claude`. Secret values (MCP `env`, headers, tokens) are masked as `••••`. `CLAUDE_CONFIG_DIR` is honoured. Open an item for its details: **Type /name** sends `/name ` to the focused pane without pressing Enter (skills and commands), **Open file** opens the source in your default editor, and **Copy path** copies it.
- **Past conversations**: folders where you used Claude Code show a speech-bubble icon and a collapsed **Conversations N** group with the most recent conversations. Double-click one, or choose **Resume**, to open a new pane in that folder and run `claude --resume <id>`. The folder menu has **claude --continue here**. Only the working directory, the start of the first message and the file time are read, and they are kept in memory only.

### Key bindings

Default key bindings (Windows). Layout and tab keys work even while a shell has the focus, and take precedence over shell keys such as <kbd>Alt</kbd>+<kbd>←</kbd> in bash. Every key can be changed in the settings (`keys.bindings`). Bindings may still change before v1.0.

| Action | Keys | Mouse |
|---|---|---|
| Split right / down | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>=</kbd> / <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>-</kbd> | Pane header ▥ / ▤, or right-click ▸ Split |
| Move focus | <kbd>Alt</kbd>+<kbd>←↑→↓</kbd> | Click a pane |
| Resize (5 %) | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←↑→↓</kbd> | Drag the divider (double-click = 50:50) |
| Zoom | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> | Pane header □ or double-click the header |
| Close pane | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>W</kbd> | Pane header × |
| Move / swap panes | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd> (swap) | Drag the header ≡ onto another pane's edge (move) or centre (swap) |
| New tab | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> | **+** in the tab bar |
| Next / previous tab | <kbd>Ctrl</kbd>+<kbd>Tab</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Tab</kbd> | Click a tab, or scroll the tab bar |
| Go to tab 1–9 | <kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd> | — |
| Rename / reorder / close a tab | — | Double-click / drag / middle-click or × |
| Move a pane to another tab | — | Drag the header ≡ onto a tab, or onto **+** for a new tab |
| Open a folder from history | <kbd>Enter</kbd> in the sidebar | Double-click, or drag it onto a pane |
| Search the tree | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> | Search box in the title bar |
| Show / hide the sidebar | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>E</kbd> | — |
| Show / hide the toolkit | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd> | Drag its left edge to resize |
| Open settings | <kbd>Ctrl</kbd>+<kbd>,</kbd> | Settings button in the title bar |

**Prefix mode (tmux style, off by default).** Set `"keys": { "prefix": "ctrl B" }` in the settings. After the prefix, the next key within 1.5 seconds is read as a command, and `PREFIX` shows in the status bar while Tanager waits.

| After the prefix | Action |
|---|---|
| <kbd>%</kbd> / <kbd>"</kbd> | Split right / down |
| <kbd>←↑→↓</kbd> | Move focus |
| <kbd>Ctrl</kbd>+<kbd>←↑→↓</kbd> | Resize |
| <kbd>z</kbd> / <kbd>x</kbd> | Zoom / close pane |
| <kbd>{</kbd> / <kbd>}</kbd> | Swap left / right |
| <kbd>c</kbd> / <kbd>n</kbd> / <kbd>p</kbd> | New / next / previous tab |
| <kbd>1</kbd>–<kbd>9</kbd>, <kbd>0</kbd> | Go to tab 1–9, tab 10 |

Tanager learns where each shell is through a small shell-integration hook that reports the current directory after every prompt (OSC 7 for bash, OSC 9;9 for PowerShell and cmd). It never records the commands you type or their output — only directories.

### Settings

<kbd>Ctrl</kbd>+<kbd>,</kbd> opens `%APPDATA%\Tanager\config.json` in your default editor. Save the file and the changes apply at once, without a restart — including the theme and the font of running terminals. Every key is optional. A wrong value is reported in the status bar and falls back to its default. Tanager itself only writes the shell choice and start directories, so everything else stays as you wrote it.

```jsonc
{
  "openPlacement": "RIGHT",                                  // RIGHT | DOWN | NEW_TAB
  "appearance": { "theme": "SYSTEM", "animations": "AUTO" },  // SYSTEM | DARK | LIGHT · AUTO | ON | OFF
  "terminal": { "font": "D2Coding", "size": 14, "lineHeight": 1.2, "scrollback": 10000 },
  "history": { "maxEntries": 2000, "exclude": ["/tmp/**", "**/node_modules/**"] },
  "monitor": { "enabled": true, "intervalSec": 2, "items": ["CPU", "MEMORY", "DISK", "WSL"],
               "thresholds": { "cpu": 0.90, "cpuSustainSec": 10, "memory": 0.85, "disk": 0.90 } },
  "keys": { "prefix": null, "bindings": { "pane.splitRight": "alt shift EQUALS" } },
  "toolkit": { "importClaudeProjects": true }                // false = do not read past Claude Code conversations
}
```

The values above are the defaults, except `keys.bindings`, which is empty by default (the line shows an override). The terminal font must contain Korean glyphs; otherwise Tanager keeps D2Coding and warns you. `toolkit.paths` can point the toolkit to non-default Claude Code locations — see the [design document](docs/plans/02-SDD.html) §9.3.

## Build from source

**Requirements**

- Git
- Any JDK 17 or newer on `PATH` to start Gradle. The project itself builds with **Java 25**, which Gradle downloads automatically if it is missing.
- Windows for running the app and building the package. Core modules and tests also build on Linux / WSL.

```bash
git clone https://github.com/jjjuuuun/tanager.git
cd tanager
./gradlew check                      # format check + all tests + architecture rules + coverage
./gradlew :bootstrap:run             # run the app
./gradlew :bootstrap:jpackageImage   # Windows: app/bootstrap/build/jpackage/Tanager/Tanager.exe
```

On Windows use `gradlew.bat` instead of `./gradlew`. When the same working tree is built from both WSL and Windows, WSL writes to `build/wsl/` so the two never mix.

## Project structure

Hexagonal architecture in Gradle modules ([ADR-0002](docs/adr/0002-hexagonal-multimodule.md)). Dependencies point inwards and are enforced by ArchUnit.

```
app/
├── domain/                pure Java rules (no I/O, UI or threads)
├── application/           use cases and ports
├── adapter/
│   ├── pty/               terminals via pty4j / ConPTY
│   ├── persistence/       state and settings (JSON)
│   └── toolkit/claude/    reads Claude Code configuration (read-only)
├── platform/
│   ├── windows/           WSL · PowerShell 5.1 · cmd specifics
│   └── macos/             macOS specifics (v1.1.0)
├── ui/                    Swing + FlatLaf + JediTerm UI
├── bootstrap/             composition root and packaging
└── architecture/          ArchUnit rules
build-logic/               shared Gradle convention plugins
docs/                      plans (HTML) and ADRs
```

Tech stack: Java 25 · Gradle 9.9 · Swing + FlatLaf · JediTerm · pty4j · Jackson · JUnit 6 · jqwik · ArchUnit · jpackage.

## Contributing

- **Branches:** `dev` is the integration branch; every change goes through a pull request into `dev` and is squash-merged. `main` only receives releases (`dev → main` merge commit, then a `vX.Y.Z` tag).
- **Commits:** [Conventional Commits](https://www.conventionalcommits.org/) with a required module scope, e.g. `feat(ui): add sidebar folder tree`.
- **Tests first:** RED → GREEN → REFACTOR. Domain coverage ≥ 90 %, application ≥ 80 %.
- **One-time setup after cloning:**

  ```bash
  git config core.hooksPath .githooks     # commit-message and branch checks
  git config commit.template .gitmessage
  git config core.autocrlf false          # line endings come from .gitattributes
  ```

The full rules (in Korean) are in [`.claude/rules/git.md`](.claude/rules/git.md).

## Documentation

- [Development plan](docs/plans/01-프로젝트-구성-설계.html) — stack, structure, methodology, Git strategy, CI (Korean, HTML)
- [Software design description](docs/plans/02-SDD.html) — requirements, design, roadmap (Korean, HTML)
- [Architecture decision records](docs/adr/)

## Roadmap

| Version | Milestone |
|---|---|
| v0.1.0 | Scaffolding — modules, architecture rules, platform selection, packaging ✅ |
| v0.2.0 | Single terminal — shell detection, one terminal pane, restart on exit, soft theme ✅ |
| v0.3.0 | History and folder tree — directory tracking, folder → session tree, pin and search ✅ |
| v0.4.0 | Splits — split, resize, zoom, swap and move with keyboard and mouse, open from the tree ✅ |
| **v0.5.0** | Restore, tabs, settings, themes, resource monitor — with a preview of the toolkit and Claude Code conversations ✅ |
| v1.0.0 | Toolkit panel and stabilisation (next, planned) |
| v1.1.0 | macOS |

## License

Tanager is released under the [MIT License](LICENSE). Third-party components (JediTerm, pty4j, JNA, FlatLaf, Jackson and others) are used under their own licenses.
