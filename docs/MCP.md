# AI Integration (MCP Server)

The launcher can run an embedded [Model Context Protocol](https://modelcontextprotocol.io) server so
AI clients such as Claude Code can inspect running games, write Java scripts and execute them inside an
instance, take screenshots, press keys and read network traffic.

> **Security:** `run_script` executes arbitrary Java code inside the launcher process with your user
> permissions. The server is **off by default**, listens on `127.0.0.1` only, rejects requests from
> non-local browser origins, and requires a bearer token. Every tool call is shown in the
> **MCP log** tab.

## Setup

1. Run the launcher with a **JDK** if you want `run_script`: it compiles Java in memory. On a JRE the
   server still works but does not offer `run_script` (Settings ▸ AI / MCP says so).
2. Open **Settings ▸ AI / MCP**, tick **Enable MCP server**, pick a port (default `7790`) and press **OK**.
3. Click **Copy Claude Code command** and run it in a terminal. It looks like:

   ```bash
   claude mcp add --transport http j2me http://127.0.0.1:7790/mcp \
     --header "Authorization: Bearer <token>"
   ```

4. Run a profile from the **Library**, then ask the AI to work with it.

**Regenerate** issues a new token and restarts the server, so clients using the old token stop working.

## Tools

| Tool | Purpose |
|------|---------|
| `list_instances` | Running instances: id, game, profile, state, MIDlet JAR, display size, speed, packet-capture flag |
| `list_classes` | Class names in the MIDlet JAR (optional substring `filter`) |
| `describe_class` | Superclass, interfaces, fields (with current static values), constructors, methods |
| `run_script` | Compile and run Java inside an instance; returns the log, the result or the exception. Only offered with a JDK |
| `screenshot` | PNG of the instance screen (`scale` 1 to 4) |
| `send_key` | `UP` `DOWN` `LEFT` `RIGHT` `FIRE` `SOFT1` `SOFT2` `0`-`9` `STAR` `POUND` `CLEAR`, any character, or `VK_*`; `action` press/down/up, `repeat`, `holdMs` |
| `tap` | Click at (x, y) in screenshot coordinates |
| `set_packet_capture` | Turn packet capture on or off for an instance |
| `get_packets` | Recent packets as hex; pass `afterSeq` to poll only new ones |
| `get_connections` | Recent connection attempts (redirects, proxy, errors) |

## Writing scripts

`run_script` accepts a **method body** by default. These names are in scope:

| Name | Meaning |
|------|---------|
| `ctx` | The `InjectionContext` (instance id, game, profile, `isStopRequested()`) |
| `app` | The MIDlet `ClassLoader` |
| `log` | `log.info / success / warn / error(...)` |
| `print(o)` | Shortcut for `log.info` with readable arrays |
| `cls(name)` | Load a game class |
| `get(target, field)` / `set(target, field, value)` | Read or write a field, including private and inherited ones |
| `call(target, method, args...)` | Invoke a method by name and argument count |
| `fields(target)` | Dump all fields with their values |

`target` is an object, a `Class`, or a class-name `String`. Use a `Class` or a class name for static members.
`java.util.*` and `java.lang.reflect.*` are imported. Game classes, including obfuscated default-package
ones, and the MIDP API (`javax.microedition.*`) are on the compile classpath, so you can use them directly.
`return x;` reports `x` as the result.

```java
// Read a static singleton and dump it
Object game = get("GameCanvas", "instance");
return fields(game);
```

```java
// Give the player money (obfuscated names found with describe_class)
Object player = get("b", "a");
set(player, "c", 999999);
return get(player, "c");
```

You can also send a full class that implements
`me.kitakeyos.j2me.domain.injection.model.InjectionEntry` (`execute(InjectionContext ctx)`), the same
contract as plugin entries ([INJECTION.md](INJECTION.md)).

Scripts run on a thread that belongs to the instance, so speed control applies to them and they are
stopped when the instance shuts down. `timeoutMs` (default 10 s, max 120 s) caps how long the call waits.
A script that ignores interrupts keeps running after the timeout.
