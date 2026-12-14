# Plugins: entries and hooks

A **plugin** is a JAR you build yourself and attach to one game in the **Library**. It can hold:

- **Entries**: classes that implement `InjectionEntry`. You run them by hand against a running
  instance (instance card ▸ ⋯ ▸ **Run plugin entry**, or the **Dev** tab).
- **Hooks**: classes annotated with `@Hook`. They are installed when an instance of the game starts and
  intercept game methods. See [HOOKING.md](HOOKING.md).

One JAR can contain both.

## Adding a plugin

1. Library ▸ right-click the game ▸ **Add plugin…** ▸ choose the JAR.
2. The plugin appears under the game. **Details…** lists the entries and hooks found, and the classes that
   were skipped with the reason (missing no-arg constructor, class not found, …).
3. By default a plugin applies to every profile of the game. **Profiles…** limits it to chosen profiles;
   **Enabled** turns it off without removing it.

The launcher reads the JAR from where you built it (it loads a temp copy, so the file is never locked) and
checks it every 2 seconds. Rebuild and the plugin reloads by itself. Entries pick up the new code on the
next run. Hooks are bytecode changes made when the game loads a class, so the instance card shows
*Plugin hooks changed* with a **Restart** button when a running instance has hooks that are out of date.

## Writing an entry

Build against the launcher JAR with `provided` scope (`mvn install -DskipTests` on this project first):

```xml
<dependency>
    <groupId>me.kitakeyos.j2me</groupId>
    <artifactId>J2MELauncher</artifactId>
    <version>1.0.3</version>
    <scope>provided</scope>
</dependency>
```

```java
import me.kitakeyos.j2me.domain.injection.model.InjectionContext;
import me.kitakeyos.j2me.domain.injection.model.InjectionEntry;

public class GiveMoney implements InjectionEntry {
    @Override
    public void execute(InjectionContext ctx) throws Exception {
        ctx.log().info("Running on " + ctx.appName() + " · " + ctx.profileName());
        Object player = ctx.get("b", "a");          // static field a of class b
        ctx.set(player, "c", 999999);
        ctx.print(ctx.fields(player));
    }
}
```

The class needs a public no-arg constructor. Exceptions you throw are logged with their stack trace.

### `InjectionContext`

| Member | Meaning |
|--------|---------|
| `instanceId()`, `appName()`, `profileName()` | Which instance the entry runs on |
| `appClassLoader()` | The MIDlet `ClassLoader` |
| `log()` | `info / success / warn / error(...)`, shown in the Dev tab |
| `cls(name)` | Load a game class |
| `get(target, field)` / `set(target, field, value)` | Read or write a field, including private and inherited ones |
| `call(target, method, args...)` | Invoke a method by name and argument count |
| `fields(target)` | All fields with their values, as text |
| `print(o)` | `log().info` with readable arrays |
| `isStopRequested()` | True after the user pressed **Stop**; check it in long loops |

`target` is an object, a `Class`, or a class-name `String` (use a class or a name for static members).

Game classes can also be used directly: the plugin classloader looks in the plugin JAR first, then the
launcher API, then the game. Put the game JAR on your compile classpath (`system` scope) to write typed
code.

## Threading and stopping

Entries run on a thread that belongs to the instance, so speed control applies and the thread is stopped
when the instance shuts down. **Stop** in the Dev tab interrupts the thread and sets
`isStopRequested()`. Code that neither checks the flag nor reacts to interrupts runs until it returns.

## Script console

With a JDK (not a JRE), the Dev tab also has a script console: type a method body and run it with
Ctrl+Enter. It sees `ctx`, `app`, `log` and the helpers above (`cls`, `get`, `set`, `call`, `fields`,
`print`, `stopped()`). The console is hidden when no compiler is available. The same engine backs the MCP
`run_script` tool ([MCP.md](MCP.md)).
