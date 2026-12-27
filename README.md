# Tanager

<img src="docs/brand/tanager-logo.svg" width="96" height="96" alt="Tanager logo">

**English** | [한국어](README.ko.md)

[![CI](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/jjjuuuun/tanager/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/release-v1.3.1-blue)](https://github.com/jjjuuuun/tanager/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

A desktop terminal manager for Windows. Split **WSL**, **Windows PowerShell 5.1**, **cmd** and **Git Bash** terminals in one window like tmux, and keep every directory you have worked in as a **folder tree** — so after a reboot you know exactly where you left off.

> [!NOTE]
> **Latest release: v1.3.1**, which fits the window to the screen when you unplug a monitor. New in 1.3.0: see Claude Code at work. Panes mark when Claude Code waits for you and show how full its context is, conversations that were running reopen after a restart, and running subagents appear under their conversation. Rename and archive conversations, see the lines each conversation changed, and find auto memory, account skills and plugins in the toolkit. Copy on select, paste files from File Explorer as paths, and notifications on the rail. **Needs Claude Code 2.1.275 or later** ([Claude Code version](#claude-code-version)), saves `state.json` in a format older versions open read-only, and connects Claude Code usage by adding lines to your status line script (you can turn this off). See the [roadmap](#roadmap).

## Why Tanager?

If you run Claude Code (or any long-lived shell work) inside WSL, a reboot wipes out where you were: which project, which subfolder, which shell. Tanager remembers every working directory per environment, shows them as a tree on the left, and reopens your layout with each pane back in its last directory.

## Features

| Feature | Since |
|---|---|
| WSL distros, Windows PowerShell 5.1 and cmd in one window (auto-detected) | v0.2.0 |
| Soft, eye-friendly theme (rounded corners, short transitions), Korean-ready terminal font (D2Coding) | v0.2.0 |
| Folder tree of every directory you visited, per environment; pin, alias, search | v0.3.0 |
| tmux-style splits — split, resize, move, swap, zoom, close — **with keyboard and mouse** | v0.4.0 |
| Restore tabs, splits and each pane's last directory after a restart | v0.5.0 |
| Tabs, custom key bindings, tmux-style prefix mode | v0.5.0 |
| System / dark / light theme, status bar with CPU, memory and disk (including the WSL VM) | v0.5.0 |
| Toolkit panel: Claude Code skills, subagents, `CLAUDE.md`, MCP servers, hooks and permissions available in the selected folder | v1.0.0 (preview in v0.5.0) |
| Past Claude Code conversations under each folder in the sidebar, resumed with `claude --resume` | v1.0.0 (preview in v0.5.0) |
| Menu bar, command palette, settings window, terminal colour schemes | v1.0.0 |
| Pick a shell for a new tab or split, reopen a pane with another shell, set the default shell | v1.0.0 |
| Rail switches the left sidebar between folders and toolkit, resizable sidebar, Tanager stays open after the last pane closes, **Settings** menu and theme button on the rail | v1.1.0 |
| One-line status bar with `[Windows]` / `[WSL]` tags, live graphs, four colour levels and WSL CPU; settings saved with **Save** / **Apply**; interface language choice | v1.1.0 |
| Git Bash (auto-detected when Git for Windows is installed), program file of each shell in **Settings › Shell** | v1.2.0 |
| Extended keys for programs that ask for them, such as <kbd>Shift</kbd>+<kbd>Enter</kbd> in Claude Code; default keys that stay out of the way of shells | v1.2.0 |
| Conversations directly under their folder with a green dot for running ones, **Local** / **Global** groups in the toolkit, drop a pane on the empty part of the tab row for a new tab | v1.2.0 |
| Claude Code 5-hour and weekly usage icon, **Artifacts** view (what Claude made in a folder) and **Claude data** view (how much space it takes) | v1.2.0 |
| Pane header shows when Claude Code waits for you and its context use; conversations that were running reopen after a restart; running subagents and background commands under their conversation | v1.3.0 |
| Rename and archive conversations; lines changed per conversation and a side-by-side view of the changes in **Artifacts** | v1.3.0 |
| Toolkit shows auto memory, skills from your claude.ai account and plugins, and warns about an old Claude Code; usage connects by itself | v1.3.0 |
| Copy on select, paste or drop files from File Explorer as paths, notifications on the rail, loading indicators | v1.3.0 |
| macOS | v2.0.0 (planned) |

PowerShell 7 (`pwsh`), custom shell profiles and standalone MSYS2 or Cygwin are intentionally out of scope.

## Install

**Requirements:** Windows 10 or 11 (x64; tested on Windows 11). No Java installation needed — a trimmed Java runtime is bundled.

Download one of these from the [latest release](https://github.com/jjjuuuun/tanager/releases). Neither needs administrator rights.

- **Installer** `Tanager-<version>-windows-x64.msi` — installs for the current user into `%LOCALAPPDATA%\Tanager` and adds **Tanager** to the Start menu. To uninstall, remove Tanager in **Settings → Apps**.
- **Zip** `Tanager-<version>-windows-x64.zip` — unzip it anywhere and run `Tanager\Tanager.exe`. To uninstall, delete the folder.

**The app is not code-signed** ([ADR-0022](docs/adr/0022-v1-code-signing-unsigned.md)). The first time you run it, Windows SmartScreen may show **"Windows protected your PC"** with an unknown publisher. Choose **More info**, then **Run anyway**.

Each release also includes `SHA256SUMS.txt`, the SHA-256 checksums of its files (since v0.5.0). To check that a download matches the release, run `Get-FileHash <file> -Algorithm SHA256` in PowerShell and compare the hash with the line for that file (letter case does not matter), or run `sha256sum -c --ignore-missing SHA256SUMS.txt` in the download folder (WSL or Git Bash).

## Usage

### The window

- **Title bar**: the logo, the menu bar (**File**, **Edit**, **View**, **Terminal**, **Settings**, **Help**) and a search box in the middle.
- **Rail** on the left: **Folders**, **Toolkit**, **Artifacts** and **Claude data** choose what the sidebar shows. Clicking the view that is already shown collapses the sidebar. At the bottom are the notification icon, the Claude Code usage icon and the theme button (a sun or a moon), which chooses **Dark**, **Light** or **System**.
- **Sidebar**: drag its right edge to change its width (double-click the edge for the default width), or use **View › Wider sidebar / Narrower sidebar**. **«** in its header collapses it.
- **Tab row** above the terminals: **+** opens a tab with the default shell and **▾** lets you choose the shell. Drop a pane's header on **+**, or anywhere to the right of it, to move the pane to a new tab.
- **Panes**: each header shows the environment and the current directory and, while Claude Code runs in the pane, its context use (`ctx 45%`) and **Waiting for you** when it waits for your input. The focused pane and the pane under the mouse also show ▥ ▤ (split), □ (zoom), **⋯** (the pane menu) and × (close).
- **Notifications** (icon at the bottom of the rail): Tanager's messages, such as a setting that could not be used, are collected here instead of the status bar. The icon blinks in the warning colour with an unread count when something new arrives; click it, or use **View › Show notifications**, for the recent ones with their time and **Copy path**.
- **Status bar**: the current directory and, on one line, a `[Windows]` group and, while a WSL pane is open, a `[WSL <distro>]` group, for example `[Windows] CPU ▁▃ 4%   Memory ▂▃ 10.3/15.7 GB (66%)   Disk C: 120/456 GB (26%)  │  [WSL Ubuntu-24.04] CPU ▁ 2%   Memory ▁▂ 1.6/10.7 GB (15%)   Disk 121/1007 GB (12%)`. Each item reads name → graph → value.
- **Empty screen**: closing the last pane keeps Tanager open and shows a button for each shell it found, with the default marked. Quit with the window's close button, <kbd>Alt</kbd>+<kbd>F4</kbd> or **File › Exit**.

### Working with Tanager

1. Launch `Tanager.exe`. The first time, Tanager lists the shells it found on this PC — your WSL distros, Windows PowerShell 5.1, cmd and, if Git for Windows is installed, Git Bash. Pick one with the arrow keys and <kbd>Enter</kbd> (or <kbd>1</kbd>–<kbd>9</kbd>).
2. After that, Tanager **reopens your last workspace**: tabs, splits, each pane's shell and last directory, the focused pane and the window position. Each pane starts a new shell in its last directory (running programs are not restored). If Claude Code was running in a pane, that pane runs `claude --resume <id>` to continue the conversation (turn this off in **Settings › Toolkit**). A directory that no longer exists opens in the home directory with a notice in the pane header.
3. The shell runs in a full terminal (ConPTY). Korean text and IME input work thanks to the bundled D2Coding font.
4. As you `cd`, the pane header and the status bar show where the shell is, and the folder appears in the **sidebar** under its environment ("WSL · Ubuntu", "Windows"; Git Bash folders are under "Windows"). Past Claude Code conversations are directly under their folder; open shells are not listed in the tree. Folders that no longer exist are greyed out.
5. Split the window with the keys below or the pane header buttons. Drag the dividers to resize, and drag a pane by its header (≡) onto another pane to move or swap it.
6. **Tabs**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> or **+** opens one. Double-click a tab to rename it, drag tabs to reorder them, and drag a pane's header onto a tab to move the pane there. Drop it on **+**, or on the empty space to the right, for a new tab (also **Terminal › Move this pane to a new tab**). A pane that is alone in its tab stays where it is.
7. **Choose a shell**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd>, **▾** in the tab row or the pane menu opens any shell **in a new tab**, **to the right** or **below** (<kbd>Alt</kbd>+click in the **▾** list splits to the right). The pane menu can also **Reopen with another shell** — the folder is kept and translated between WSL and Windows (`/mnt/c/work` → `C:\work`) — and **Use as default shell** for the panes you open next.
8. **Search box and command palette**: <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> finds folders in the sidebar. Type `>` first, or press <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd>, to find any menu command by name and run it with <kbd>Enter</kbd>.
9. In the sidebar:
   - Double-click a folder, press <kbd>Enter</kbd> or drag it onto a pane to open it in a new pane (drop it in the centre of a pane for a new tab). Right-click it for **Open here ▸ Right / Below** and **Open with another shell ▸** — WSL and Windows paths are translated.
   - Double-click a conversation to resume it. A green dot marks a conversation that is running in a Tanager pane now, an amber dot one that is waiting for you, and its running subagents and background commands are listed under it.
   - Right-click a conversation to **Rename…** (<kbd>F2</kbd>) or **Archive** it. Archived conversations are hidden; **Show archived conversations** in the folder menu brings them back.
   - The folder menu (right-click, the menu key or <kbd>Shift</kbd>+<kbd>F10</kbd>) also copies the path, pins, sets an alias, hides or removes it from history.
10. The **status bar** shows CPU and memory with a small graph of recent use (0–100 %), and colours CPU, memory and disk by level: low (under 50 %), moderate, high (75 % and up) and critical (your warning threshold and up; for CPU, after it lasts 10 seconds). The tooltip shows the level and where each level starts. The Windows disk is the drive of the focused pane, or the system drive when the pane is in WSL's own file system. The WSL group shows the CPU and memory used inside WSL and its Linux disk; it is measured every 5 seconds and only while a WSL pane is open, so a stopped WSL VM is never woken up. Click an item to open Task Manager or Disk Cleanup, and right-click to turn items off. When the bar is narrow, the graphs are hidden first, then the percentages. **View › Status bar** hides the whole bar.
11. **View** also changes the terminal text size (<kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>0</kbd>, 8–32 pt). The text size change is temporary and does not touch your font size setting. The theme is in the **Settings** menu and on the rail.
12. When a shell exits, its pane shows the exit code. <kbd>Enter</kbd> restarts it in the last directory it reported, <kbd>Tab</kbd> picks another shell and <kbd>Esc</kbd> closes the pane. Closing the last pane or tab shows the empty screen; pick a shell there or open a folder from the sidebar to start again.

The theme follows the Windows light / dark mode unless you choose one. The interface language follows the Windows display language (English, or Korean when it is Korean) unless you choose one in **Settings › General › Language**. History and the workspace are saved to `%APPDATA%\Tanager\state.json` within a second of every change.

### Claude Code: toolkit, conversations, artifacts and usage

All of these only read files and never change your Claude Code settings, except the automatic usage connection described under **Usage**.

- **Toolkit** (a view in the left sidebar: **Toolkit** on the rail or <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd>; it replaces the folder tree while shown): select a folder or a conversation, or `cd` in the focused pane, to see the Claude Code skills and commands, subagents, memory (`CLAUDE.md`, rules), MCP servers, hooks and permissions that apply there. Items are in two groups: **Local** (used only in this folder: the project, personal settings and parent folders) and **Global** (used in every folder: your home folder and your organization). Besides your own `.claude/` files, the toolkit lists Claude Code's auto memory for the folder (**Auto**), skills synced from your claude.ai account (**Account**) and the skills, commands, subagents, hooks and MCP servers of your installed plugins (**Plugin**; items of a turned-off plugin are dimmed with **Off**). Badges tell local, parent and managed items apart, and shadowed items are greyed out. If the Claude Code of that environment is older than 2.1.275, a line above the list says so. WSL panes read the distro's own `~/.claude`. Secret values (MCP `env`, headers, tokens) are masked as `••••`. `CLAUDE_CONFIG_DIR` is honoured. **Find** (<kbd>Ctrl</kbd>+<kbd>F</kbd>) narrows the list. Open an item for its details: **Type /name** sends `/name ` to the focused pane without pressing Enter (skills and commands), **Open file** opens the source in your default editor, and **Copy path** copies it (the button shows ✓ for a moment).
- **Past conversations**: folders where you used Claude Code show a speech-bubble icon with the number of conversations, and the 20 most recent ones directly under the folder (**Show more** adds 20). Double-click one, or choose **Resume**, to open a new pane in that folder and run `claude --resume <id>`. The folder menu has **claude --continue here**. Only the working directory, the start of the first message and the file time are read, and they are kept in memory only. A green dot marks a conversation that is running in a Tanager pane now; Tanager checks every 5 seconds, using only the conversation ID, process number and start time that Claude Code saves for each process, and whether the process was started from a Tanager pane. In WSL, conversations in a tmux server or an editor started from a Tanager pane get a dot too.
  - **Waiting for you**: when Claude Code finishes or asks for permission in a pane you are not looking at, the pane header, its tab and the conversation get an amber dot until you focus the pane. Tanager reads this from the status Claude Code puts in the terminal title.
  - **Running work**: the subagents (name, type, elapsed time) and background commands of a running conversation are listed under it, read-only, and disappear when they finish.
  - **Rename and archive**: right-click a conversation for **Rename…** (<kbd>F2</kbd>; a name set with `/rename` is the default) and **Archive**. Archived conversations leave the tree and the folder count; the folder menu has **Show archived conversations**. Names and archive marks are kept only in Tanager's `state.json`, and the **Artifacts** and **Claude data** views use the same names.
  - **After a restart**: a pane that was running a conversation when you closed Tanager runs `claude --resume <id>` again in its last folder. If the record is gone or the conversation is open elsewhere, only the shell opens. Turn it off with **Settings › Toolkit › Reopen previous Claude Code conversations**.
- **Artifacts** (on the rail): what Claude made in the folder you selected, or in the folder of the focused pane. **Files made and changed** lists the files of each conversation (named as in the folder tree), including those of subagents; files made by running commands are not included. **Temporary files** and **Subagent work folders** show what is left over. Each file and conversation shows the lines added and removed (`+N −M`); right-click a file › **View changes** for a read-only side-by-side comparison of the file before the conversation first edited it (Claude Code's rewind snapshot) and the file now, without git. Double-click to open, right-click to copy the path. Files that could run when opened, such as `.bat` or `.py`, open their folder instead. Conversations are read only while this view is shown, and only paths are kept, in memory. Select a conversation in the folder tree to see only its files.
- **Claude data** (on the rail): how much space Claude Code data takes, conversations largest first. **Local** has the **Conversation history**, **Rewind snapshots** and **Session environment** of the folder (or conversation) you selected; **Global** has what cannot be tied to any folder. Sizes only; nothing can be deleted from here, and other folders in `~/.claude` are not counted.
- **Usage** (icon at the bottom of the rail): the colour shows the higher of your 5-hour and weekly Claude Code usage. Click it for the percentages, when each resets (such as `resets Thu 18:40`) and how old the values are; click outside the card to close it. ↻ reads the values again. The same script also gives the context use on the pane header (`ctx 45%`, warning colours from 75 %).
  - **It connects by itself** (on by default): when Tanager starts, and when you first open a pane of a WSL distribution, it adds one or two lines to the script that `statusLine` in that environment's `settings.json` runs, right below the line that reads the input. If there is no `statusLine`, it creates `tanager-statusline.sh` (WSL) or `tanager-statusline.ps1` (Windows) in your Claude Code user folder and adds only `statusLine` to `settings.json`. No backup is made and nothing else changes. Broken JSON, one-line commands, scripts outside your home and links are left alone.
  - **To connect it yourself**, or when automatic connection could not: click the icon, then the plug icon next to ↻ (**How to connect**), which says why it is not connected and shows the lines to add or the script to save.
  - **To turn it off**: **Settings › Toolkit › Connect Claude usage automatically** (`toolkit.autoConnectUsage`). Lines already added stay until you remove them.

  The values appear after Claude Code gives its next answer, and change only while Claude Code is working. The script saves only the usage values to `tanager-usage.json` in your Claude Code user folder (usually `~/.claude`), and the context use of each conversation to a small file per conversation next to it. If you already save usage to another file, set it in **Settings › Claude Code locations › Usage file**. Tanager does not read your sign-in.

### Claude Code version

Tanager reads files and settings that Claude Code writes. **Claude Code 2.1.275 or later** is required for every feature; with an older version the toolkit shows "Claude Code 2.1.275 or later is required — this environment has X.Y.Z" above the list. Tanager checks `claude --version` once per environment while a pane of that environment is open (it never wakes a WSL distro without a pane). Update with `claude update`.

| Feature | Claude Code |
|---|---|
| Resume a past conversation (`claude --resume`, `--continue`) | 0.2.93 |
| `CLAUDE_CONFIG_DIR` | 1.0.6 |
| Toolkit: hooks · subagents | 1.0.38 · 1.0.60 |
| Usage and context from the status line | 1.0.71 (status line), 2.1.6 (`context_window.used_percentage`), 2.1.80 (`rate_limits`) |
| Toolkit: plugins · skills · `.claude/rules/` | 2.0.12 · 2.0.20 · 2.0.64 |
| Rewind snapshots (Claude data, conversation diff) | 2.0.0 |
| Toolkit: auto memory | 2.1.59 |
| Waiting-for-input indicator (status in the tab title; does not work if the tab title is turned off in `/plugin`, from 2.1.333) | 2.1.228 |
| Toolkit: skills and plugins synced from your claude.ai account | **2.1.275** |
| Conversation files, running sessions, subagent transcripts, `session-env` | not documented — checked with 2.1.337 |

### Key bindings

Default key bindings (Windows). Tanager's keys work even while a shell has the focus, and the shell does not receive them. The defaults avoid the keys that shells and Claude Code use, except <kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd>. Every key can be changed in **Settings › Keys** (`keys.bindings` in `config.json`), which warns you when you pick a key that shells or Claude Code use.

**Changed in v1.2.0:** move focus was <kbd>Alt</kbd>+arrows, swap was <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd>, and text size was <kbd>Ctrl</kbd>+<kbd>=</kbd> / <kbd>-</kbd> / <kbd>0</kbd>. Keys you set yourself are kept. If <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+arrows clash with a shortcut of your graphics driver, choose other keys.

| Action | Keys | Mouse |
|---|---|---|
| Split right / down | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>=</kbd> / <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>-</kbd> | Pane header ▥ / ▤, or **⋯** ▸ Split |
| Move focus | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>←↑→↓</kbd> | Click a pane |
| Resize (5 %) | <kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←↑→↓</kbd> | Drag the divider (double-click = 50:50) |
| Zoom | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Z</kbd> | Pane header □ or double-click the header |
| Close pane | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>W</kbd> | Pane header × |
| Move / swap panes | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>Shift</kbd>+<kbd>←→</kbd> (swap) | Drag the header ≡ onto another pane's edge (move) or centre (swap) |
| New tab (default shell) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>T</kbd> | **+** in the tab row |
| Choose a shell (new tab, right, below, reopen, default) | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Space</kbd> | **▾** in the tab row, or **⋯** in the pane header |
| Next / previous tab | <kbd>Ctrl</kbd>+<kbd>Tab</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>Tab</kbd> | Click a tab, or scroll the tab row |
| Go to tab 1–9 | <kbd>Ctrl</kbd>+<kbd>1</kbd>–<kbd>9</kbd> | — |
| Rename / reorder / close a tab | — | Double-click / drag / middle-click or × |
| Move a pane to another tab | — | Drag the header ≡ onto a tab |
| Move a pane to a new tab | — (can be set) | Drag the header ≡ onto **+** or the empty space to its right, or **Terminal › Move this pane to a new tab** |
| Open a folder from history | <kbd>Enter</kbd> in the sidebar | Double-click, or drag it onto a pane |
| Find folders | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>F</kbd> | Search box in the title bar |
| Open in folder… | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>O</kbd> | **File** menu |
| Command palette | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>P</kbd> | Type `>` in the search box |
| Show folders in the sidebar, or collapse it | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>E</kbd> | **Folders** on the rail, or **View › Folders** |
| Show the toolkit in the sidebar, or collapse it | <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>K</kbd> | **Toolkit** on the rail, or **View › Toolkit** |
| Show artifacts / Claude data in the sidebar, or collapse it | — (can be set) | **Artifacts** / **Claude data** on the rail or in the **View** menu |
| Sidebar width | — | Drag the sidebar's right edge (double-click = default width), or **View › Wider sidebar / Narrower sidebar** |
| Terminal text bigger / smaller / original size | <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>=</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>-</kbd> / <kbd>Ctrl</kbd>+<kbd>Alt</kbd>+<kbd>0</kbd> | **View** menu |
| Settings | <kbd>Ctrl</kbd>+<kbd>,</kbd> | **Settings › Settings…** |
| Theme | — | The theme button at the bottom of the rail, or **Settings › Theme** |
| Menu bar | <kbd>Alt</kbd> (press and release), then the underlined letter | Click a menu |

<kbd>Alt</kbd> pressed together with another key, such as <kbd>Alt</kbd>+<kbd>F</kbd>, is not taken by the menu bar and goes to the shell. Copy and paste in the terminal are <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>C</kbd> / <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>V</kbd> (also in the **Edit** menu). With **Copy on select** (on by default, **Settings › Terminal**), text you select with the mouse is copied as soon as you finish selecting; in programs that use the mouse, such as vim or tmux, hold <kbd>Shift</kbd> while dragging. Files copied in File Explorer are pasted as paths in the pane's shell format (`/mnt/c/…` in WSL, `/c/…` in Git Bash, `C:\…` in PowerShell and cmd), quoted when needed and without pressing Enter; dropping files on a pane does the same.

Programs that ask for extended keys (the kitty keyboard protocol), such as Claude Code, get <kbd>Shift</kbd>+<kbd>Enter</kbd>, <kbd>Ctrl</kbd>+<kbd>Enter</kbd> and similar keys as separate keys.

**Prefix mode (tmux style, off by default).** Set a prefix key such as <kbd>Ctrl</kbd>+<kbd>Shift</kbd>+<kbd>A</kbd> in **Settings › Keys** (or `"keys": { "prefix": "ctrl shift A" }`). tmux's own <kbd>Ctrl</kbd>+<kbd>B</kbd> works too, but Claude Code uses it to run things in the background, and you would have to press it twice there. After the prefix, the next key within 1.5 seconds is read as a command, and `PREFIX` shows in the status bar while Tanager waits.

| After the prefix | Action |
|---|---|
| <kbd>%</kbd> / <kbd>"</kbd> | Split right / down |
| <kbd>←↑→↓</kbd> | Move focus |
| <kbd>Ctrl</kbd>+<kbd>←↑→↓</kbd> | Resize |
| <kbd>z</kbd> / <kbd>x</kbd> | Zoom / close pane |
| <kbd>{</kbd> / <kbd>}</kbd> | Swap left / right |
| <kbd>c</kbd> / <kbd>n</kbd> / <kbd>p</kbd> | New / next / previous tab |
| <kbd>1</kbd>–<kbd>9</kbd>, <kbd>0</kbd> | Go to tab 1–9, tab 10 |

Tanager learns where each shell is through a small shell-integration hook that reports the current directory after every prompt (OSC 7 for bash in WSL, OSC 9;9 for PowerShell, cmd and Git Bash). It never records the commands you type or their output — only directories.

### Settings

<kbd>Ctrl</kbd>+<kbd>,</kbd> or **Settings › Settings…** opens the **settings window**: General, Appearance, Terminal, Shell, Keys, Toolkit, History, Status bar and Claude Code locations. **Settings › Terminal color schemes…** and **Settings › Keyboard shortcuts…** open it at that section. **Find settings** (<kbd>Ctrl</kbd>+<kbd>F</kbd>) searches names, descriptions and JSON keys.

Changes take effect when you press **Save** (apply, save to `%APPDATA%\Tanager\config.json` and close) or **Apply** (apply and save, keep the window open) — including the theme, the font and the colours of running terminals. Changed settings are marked with a dot and the bottom of the window counts **Unsaved changes**. **Cancel**, <kbd>Esc</kbd> or the close button asks whether to **Save** or **Discard** them. **↺ Changed** puts one setting back to its default, and **Reset to defaults** does a whole category; both are saved with the rest. Values that cannot be used, such as a font without Korean glyphs or a key that is already taken, are marked, and **Save** and **Apply** stay off until you fix them.

**Language** (**General › Language**): **System** (the Windows display language), **English** or **한국어**. It applies after you restart Tanager.

**Shell programs** (**Shell**): **WSL program**, **Windows PowerShell program**, **Command Prompt program** and **Git Bash program** show the file Tanager uses, with ✓ when connected. Use **Browse…** for another location, such as the `bin\bash.exe` of a portable Git. Only the location can change: the file must be `wsl.exe`, `powershell.exe`, `cmd.exe` or `bash.exe` on a local drive. If it can no longer be used, Tanager uses the file it finds itself and says so in the status bar. New panes use the change.

**Terminal colour schemes**: Soft Midnight and Soft Paper are built in. Pick one for the dark theme and one for the light theme, or **Import scheme…** to add a `.json` scheme (it is checked first and copied to `%APPDATA%\Tanager\schemes\`).

There is no menu item to open the settings file, but you can still edit `%APPDATA%\Tanager\config.json` by hand; the changes apply when you save the file. Every key is optional, and a wrong value is reported in the status bar and falls back to its default. When Tanager writes a setting, it changes only that value in place, so your comments, key order and unknown keys stay as you wrote them.

```jsonc
{
  "openPlacement": "RIGHT",                                  // RIGHT | DOWN | NEW_TAB
  "appearance": { "theme": "SYSTEM", "animations": "AUTO",   // SYSTEM | DARK | LIGHT · AUTO | ON | OFF
                  "language": "SYSTEM" },                    // SYSTEM | EN | KO (applies after a restart)
  "terminal": { "font": "D2Coding", "size": 14, "lineHeight": 1.2, "scrollback": 10000,
                "colorScheme": { "dark": "soft-midnight", "light": "soft-paper" },
                "copyOnSelect": true },                      // false = copy only with Ctrl+Shift+C / Ctrl+Insert
  "history": { "maxEntries": 2000, "exclude": ["/tmp/**", "**/node_modules/**"] },
  "monitor": { "enabled": true, "intervalSec": 2, "items": ["CPU", "MEMORY", "DISK", "WSL"],
               "thresholds": { "cpu": 0.90, "cpuSustainSec": 10, "memory": 0.85, "disk": 0.90 } },
  "keys": { "prefix": null, "bindings": { "pane.splitRight": "alt shift EQUALS" } },
  "toolkit": { "importClaudeProjects": true,                 // false = do not read past Claude Code conversations
               "resumeOnRestore": true,                      // false = do not resume conversations after a restart
               "autoConnectUsage": true }                    // false = do not add the usage line to your status line script
}
```

The values above are the defaults, except `keys.bindings`, which is empty by default (the line shows an override). The action ids for `keys.bindings`, `toolkit.paths` (non-default Claude Code locations) and `shells.executables` (program file of each shell) are described in the [design document](docs/plans/02-SDD.html) §8.2 and §9.3.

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
│   ├── windows/           WSL · PowerShell 5.1 · cmd · Git Bash specifics
│   └── macos/             macOS specifics (v2.0.0)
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
| v0.5.0 | Restore, tabs, settings, themes, resource monitor — with a preview of the toolkit and Claude Code conversations ✅ |
| v1.0.0 | Toolkit panel and Claude Code conversations, menu bar, settings window, command palette, shell picker, stabilisation ✅ |
| v1.1.0 | Usability polish — toolkit in the sidebar, resizable sidebar, one-line status bar, empty screen, settings saved with Save / Apply, language setting ✅ |
| v1.2.0 | More shells and Claude Code views — Git Bash, shell program files, standard keys for Claude Code, simpler folder tree, Local / Global toolkit, usage icon, Artifacts and Claude data ✅ |
| v1.2.2 | Korean input and usage polish — no full-width input after a screen capture, usage card that opens with a click ✅ |
| **v1.3.0** | Claude Code at work — waiting-for-input and context use on panes, conversations that reopen after a restart, rename and archive, running subagents, changes per conversation, auto memory, account skills and plugins, automatic usage connection, copy on select, paste files as paths, notifications on the rail ✅ |
| v2.0.0 | macOS (next, planned) |

## License

Tanager is released under the [MIT License](LICENSE). Third-party components (JediTerm, pty4j, JNA, FlatLaf, Jackson and others) are used under their own licenses.
