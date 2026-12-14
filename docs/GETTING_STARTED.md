# Getting Started

> **Purpose**: Complete installation and setup guide.

---

## 📋 System Requirements

| Requirement | Minimum | Recommended |
|-------------|---------|-------------|
| **Java** | JRE 8 | JDK 11+ |
| **RAM** | 256 MB | 512 MB+ |
| **OS** | Windows 7+ / Linux / macOS | Windows 10+ |
| **MicroEmulator** | v2.0.4 | v2.0.4 |

---

## 📥 Installation

### Option 1: Download Release

1. Go to [Releases](https://github.com/kitakeyos-dev/j2me-microemulator-launcher/releases)
2. Download `j2me-microemulator-launcher.jar`
3. Download [MicroEmulator 2.0.4](https://sourceforge.net/projects/microemulator/files/microemulator/2.0.4/)
4. Extract `microemulator.jar` from the download

### Option 2: Build from Source

```bash
# Clone repository
git clone https://github.com/kitakeyos-dev/j2me-microemulator-launcher.git
cd j2me-microemulator-launcher

# Build with Maven
mvn clean package

# Output: target/j2me-microemulator-launcher-*-jar-with-dependencies.jar
```

---

## 🚀 First-Time Setup

### Step 1: Run the Application

```bash
java -jar j2me-microemulator-launcher.jar
```

### Step 2: Check the emulator

The bundled `microemulator.jar` is set up as the default emulator on first run. To add another one:
**⚙ Settings ▸ Emulators**.

### Step 3: Add a game

Click **+ Add game** at the top of the library, or drop `.jar`/`.jad` files on the window. The game
appears in the library with a first profile.

### Step 4: Run it

Double-click the profile. A card appears in the workspace: *Starting…*, then the game screen. If start-up
fails, the card shows the reason with **↻ Retry**.

```
┌──────────────────────┬──────────────────────────────────────────────────────┐
│ + Add game  ▶ Run    │ ■ Stop all  ⇄ Sync input  Scale  Performance  ⚙      │
│                      │ ┌──────────────┐ ┌──────────────┐                     │
│ ▾ My Game            │ │ My Game · P1 │ │ My Game · P2 │   (one card per      │
│    ● Profile 1       │ │  [ screen ]  │ │  [ screen ]  │    running profile)  │
│      Profile 2       │ │ 1x ⇄  ⋯      │ │ 1x ⇄  ⋯      │                     │
│    🔌 my-plugin.jar  │ └──────────────┘ └──────────────┘                     │
│                      ├──────────────────────────────────────────────────────┤
│                      │ Network │ Dev │ MCP log │ System                      │
└──────────────────────┴──────────────────────────────────────────────────────┘
```

---

## 🎮 Common Tasks

### Several accounts of one game

Right-click the game ▸ **New profile…** for each account, or **Run N clones…** to create and start
numbered profiles at once. Every profile keeps its own save data, so logins never mix.

### One proxy per account

Right-click a profile ▸ **Edit…** ▸ Proxy (SOCKS5 or HTTP, optional user/password, **Test**). For
clones, paste a proxy list in **Run N clones…**; each clone gets the next proxy.

### Redirect a server address

Network tab ▸ *Connections*, select the connection ▸ **Redirect this…**. See [NETWORK.md](NETWORK.md).

### Capture packets

Instance card ▸ ⋯ ▸ **Capture packets**, then the Network tab ▸ *Packets*.

---

## 🔧 Troubleshooting

### "MicroEmulator path not set"

**Solution**: Open **⚙ Settings ▸ Emulators** and make sure an emulator JAR is configured.

### "Class not found" when starting instance

**Possible causes**:
1. Wrong MicroEmulator version (need 2.0.4)
2. Corrupted microemulator.jar
3. Java version incompatibility

**Solution**: Re-download MicroEmulator 2.0.4

### Instance won't start

**Check**:
1. The reason on the instance card
2. Is the J2ME JAR file valid?
3. Does the JAR contain a MIDlet class?
4. Check console for error messages

### Network rules not working

**Check**:
1. Is the rule enabled?
2. Does *Applies to* include the game or profile?
3. Does the host match (exact or `*` pattern) and the port (`0` = any)?
4. Is an earlier rule matching first? Use *Where does it go?* under the rules to check.

---

## 📁 Data Directory Structure

After first run, the `data/` directory is created:

```
data/
├── j2me_launcher.properties     # Settings
├── j2me_apps.properties         # Games
├── emulators.properties         # Emulators
├── profiles.json                # Profiles
├── plugins.json                 # Plugins attached to games
├── network_rules.properties     # Redirect rules
├── apps/                        # Copied game JARs
├── icons/                       # Game icons
├── rms/<profile id>/            # Save data of each profile
└── screenshots/
```

---

## 🔗 Next Steps

After installation:

1. [CONFIGURATION.md](CONFIGURATION.md) - Detailed configuration options
2. [NETWORK.md](NETWORK.md) - Network monitoring and proxy
3. [INJECTION.md](INJECTION.md) - Plugins and script console
4. [ARCHITECTURE.md](ARCHITECTURE.md) - Understanding the codebase
