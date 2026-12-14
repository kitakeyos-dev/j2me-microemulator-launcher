# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

J2ME MicroEmulator Launcher is a Java Swing desktop app for running and managing multiple J2ME (Java 2 Micro Edition) application instances via MicroEmulator. Key capabilities: multi-instance emulation, bytecode instrumentation (ASM), network interception, and runtime Java injection.

## Build & Run

```bash
mvn clean package                    # Build fat JAR
java -jar target/j2me-microemulator-launcher-*-jar-with-dependencies.jar  # Run
mvn test                             # JUnit 4 unit tests (network, rules, hook registry)
```

Requires JDK 8+. Targets Java 8 bytecode. Maven 3.6+.

## Dependencies

- **ASM 3.1** - Bytecode manipulation (transforms J2ME JARs at load time)
- **Gson 2.10.1** - JSON processing

## Architecture

Clean Architecture with 4 layers. Dependencies flow inward toward Domain:

```
Presentation (Swing UI) -> Application (Orchestration) -> Domain (Business Logic)
                                                              ^
                                Infrastructure (Implementations) -+
```

### Layer packages under `me.kitakeyos.j2me`:

- **`domain/`** - Core business logic, no external dependencies. Contains models, repository interfaces, and services for: application management, emulator instances, network rules/logging, Java injection, speed control, graphics optimization.
- **`application/`** - Orchestration layer. `AppContext` is the composition root: builds every service and repository and is the only thing the UI receives. `LaunchService` runs/stops a profile (one instance per profile, listener events on the EDT); `EmulatorLauncher` does the reflective MicroEmulator startup. `MainApplication` is the entry point and main JFrame. `ApplicationConfig` manages settings.
- **`infrastructure/`** - Concrete implementations. Custom `EmulatorClassLoader` with reverse delegation (MIDlet classes first). ASM bytecode visitors (`InstrumentationClassVisitor`, `SystemCallInterceptor`) intercept Thread.sleep() and Socket creation. `MonitoredSocket`/streams wrap I/O for packet capture. Persistence: properties files for apps/emulators/network rules/config, JSON (Gson) for `profiles.json` and `plugins.json`. `JarPluginManager` scans, loads and hot-reloads plugin JARs; `ScriptRunner` (`infrastructure/injection`) compiles console/MCP scripts.
- **`presentation/`** - Swing UI by feature: `library/` (tree of games → profiles + plugins, `ProfileDialog`, `ProxyEditor`), `workspace/` (`WorkspacePanel` with one `InstanceCard` per running instance), `tools/` (Network, Dev = plugin entries + script console, MCP log, System tabs), `settings/SettingsDialog` (General, Emulators, Performance, AI/MCP). `common/component/Theme` holds shared colors.

### Key architectural patterns

- **Games, profiles, instances**: a game (`J2meApplication`) has profiles (`Profile`: emulator, size, speed, full display, proxy). A profile's save data lives in `data/rms/<profileId>`. An instance is the runtime of one profile; `InstanceManager` tracks them (no UI types in domain).
- **Plugins belong to a game**: `PluginManager` (domain port) / `JarPluginManager`. Entries implement `InjectionEntry.execute(InjectionContext)` and run on an `XThread` via `EntryRunner`; `@Hook` classes are registered per instance at launch (scoped to chosen profiles) and released at cleanup. MIDlet classes are rewritten with instance id ALL and `HookDispatcher` resolves the real instance at call time.
- **Per-profile network route**: `RouteContextResolver` gives `SocketConnector` the instance's game/profile/proxy; redirect rules (wildcard host, scope all/game/profile, ordered) apply first, then the profile proxy (SOCKS5/HTTP CONNECT with auth in `PlainSocketOpener`).
- **Reverse-delegation ClassLoader**: `EmulatorClassLoader` loads MIDlet classes before delegating to parent, opposite of standard Java classloading. Each emulator instance gets its own classloader for isolation.
- **Load-time bytecode transformation**: J2ME app classes are instrumented via ASM when loaded. `SystemCallInterceptor` redirects `Thread.sleep()` through `SpeedHelper` (for speed control) and `new Socket()` / `URL.openConnection()` through `SystemCallHandler` (for network monitoring/redirection/proxy).
- **Reflection-based MicroEmulator integration**: MicroEmulator is loaded at runtime via classloader; all access to its internals uses reflection since the launcher can't compile against it directly.
- **Singleton services**: `NetworkService`, `SpeedService`, `GraphicsOptimizationService` are singletons shared across all instances.
- **MCP server** (`infrastructure/mcp`): optional, off by default. Hand-rolled Streamable HTTP JSON-RPC on 127.0.0.1 (`com.sun.net.httpserver` + Gson, no SDK, Java 8 compatible), bearer-token auth. `ScriptRunner` compiles scripts in memory with `javax.tools` (needs a JDK) and runs them on an `XThread` of the target instance via the `InjectionEntry` contract; `run_script` is only registered when a compiler is available. Started/stopped by `AppContext.applyMcpSettings()`. User docs: `docs/MCP.md`.
- **i18n via ResourceBundle**: `Messages` class loads `messages.properties` (English) or `messages_vi.properties` (Vietnamese) based on `ApplicationConfig` language setting. A language change applies on the next launch (Settings shows a restart notice). Bundles are `\uXXXX`-escaped; avoid apostrophes (MessageFormat).
- **Per-instance packet tapping**: `SocketTap`/`TapStream` provide stream-based packet capture per socket. Tapping is off by default and enabled per-instance via `NetworkService.enableTapping()`. Expandable byte buffer avoids fixed-size limitations.

## Entry Point

`me.kitakeyos.j2me.application.MainApplication.main()` - builds `AppContext`, then the main window (Library | Workspace / tool tabs, status bar).

## Data Directory

Runtime state lives in `./data/`: properties files for apps, emulators, network rules and launcher config; `profiles.json`, `plugins.json`; subdirectories for cloned JARs, icons, `rms/<profileId>`, screenshots and emulator JARs. No users yet: data formats can change without migration.

## Conventions

- **Commits**: Conventional commits (`feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`)
- **Code style**: 4-space indent, UTF-8, LF line endings, 120 char max line length, same-line braces
- **Layer boundaries**: Domain must not depend on any other layer. Presentation must not depend on Infrastructure directly.
- **Branching**: `feature/name`, `fix/description`, `docs/topic`
