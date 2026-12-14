# J2ME MicroEmulator Launcher

[English](README.md) | [Tiếng Việt](README_VI.md)

## Overview

J2ME MicroEmulator Launcher is a powerful desktop application that enables running and managing multiple J2ME (Java 2 Micro Edition) application instances using MicroEmulator. Built with advanced bytecode caching and optimized memory management for fast startup and smooth operation.

## Features

### 📱 Application Management
- Smart installation with automatic metadata extraction from JAR/JAD manifests
- File cloning to prevent data loss
- Icon caching for instant display

### 📚 Library: games and profiles
- Add a game (.jar/.jad) with **+ Add game** or by dropping files on the window
- A **profile** is a saved way to run a game: emulator, screen size, speed, full display mode, proxy.
  Each profile has its own save data (RMS), so accounts never mix
- Double-click a profile to run it; **Run N clones…** creates numbered profiles in one go

### 🖥️ Workspace
- Every running profile gets a card: starting, running or failed with the reason and **↻ Retry**
- Per-card speed, input sync (⇄), screenshot, packet capture, restart and stop
- **■ Stop all**, scale, and a Performance popup (max paint FPS, stop painting when idle)

### 🌐 Network
- Every connection logged with game · profile, actual address, proxy and error
- Redirect rules with `*` host patterns, for all games, one game or one profile, in a set order
- SOCKS5 / HTTP proxy per profile with username/password and a **Test** button
- Per-instance packet capture with hex view. See [docs/NETWORK.md](docs/NETWORK.md)

### 🔌 Plugins and script console
- Attach plugin JARs to a game: **entries** you run against an instance and **@Hook** classes that
  intercept game methods, limited to chosen profiles if you want
- Plugins reload by themselves when you rebuild the JAR
- With a JDK: a script console to run Java snippets inside an instance
- See [docs/INJECTION.md](docs/INJECTION.md) and [docs/HOOKING.md](docs/HOOKING.md)

### 🤖 AI Integration (MCP)
- Embedded MCP server lets AI clients (e.g. Claude Code) inspect and script running games
- Screenshots, key/tap input, packet capture, and (with a JDK) compiling and running Java in an instance
- Off by default, localhost-only, token-protected
- See [docs/MCP.md](docs/MCP.md) for setup and tools

### ⚡ Performance
- Bytecode caching for instant subsequent startups
- Smart memory management with proper cleanup
- Cross-platform support (Windows, macOS, Linux)

## Requirements

- Java 8 or higher (a JDK, not a JRE, enables the script console and MCP `run_script`)
- MicroEmulator JAR file ([Download](https://sourceforge.net/projects/microemulator/files/microemulator/2.0.4/))
- J2ME application files (.jar or .jad)

## Installation

### From Release
1. Download the latest release JAR from [Releases](https://github.com/kitakeyos-dev/j2me-microemulator-launcher/releases)
2. Run: `java -jar j2me-microemulator-launcher.jar`

### From Source
```bash
git clone https://github.com/kitakeyos-dev/j2me-microemulator-launcher.git
cd j2me-microemulator-launcher
mvn package
java -jar target/j2me-microemulator-launcher-*-jar-with-dependencies.jar
```

## Usage

The window has the **Library** on the left and, on the right, the **Workspace** (running instances) and
tool tabs (Network, Dev, MCP log, System).

1. **Add a game**: **+ Add game**, or drop .jar/.jad files on the window. A first profile is created.
2. **Run**: double-click a profile (or select it and press Enter / **▶ Run**). Running profiles are marked
   in the library; running the same profile again brings its card to the front.
3. **More profiles**: right-click the game ▸ **New profile…** or **Run N clones…** (with an optional
   proxy list, one proxy per clone). Right-click a profile for **Edit…**, **Duplicate**, **Delete**.
4. **Emulators**: the bundled `microemulator.jar` is set up automatically; add others in
   **Settings ▸ Emulators** and pick one per profile.
5. **Network**: the Network tab for connections, packets and redirect rules; the proxy is set per profile.

## Data Directory

```
./data/
├── j2me_launcher.properties    # Settings
├── j2me_apps.properties        # Games
├── emulators.properties        # Emulators
├── profiles.json               # Profiles (proxy passwords in plain text)
├── plugins.json                # Plugins attached to games
├── network_rules.properties    # Redirect rules
├── apps/                       # Copies of game JAR/JAD files
├── icons/                      # Game icons
├── rms/<profile id>/           # Save data of each profile
├── screenshots/                # Screenshots
└── emulators/                  # Copies of emulator JARs
```

## License

MIT License - see [LICENSE](LICENSE) file.

## Acknowledgments

- Built using Java Swing for GUI
- Relies on MicroEmulator for J2ME emulation
- Inspired by the need to revive legacy Java mobile apps