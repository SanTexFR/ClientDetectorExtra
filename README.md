# 🛡️ ClientDetectorExtra

🇬🇧 **English** | 🇫🇷 [Français](README.fr.md)

**ClientDetectorExtra** is a high-performance client (brand) detection plugin designed for modern Minecraft servers. It identifies which client (Lunar, Forge, Fabric, etc.) your players are using, which mods they have installed, and keeps a full history of their clients, with full support for Bedrock players via Geyser.

---

## 🚀 Features

- **⚡ Extreme Performance:** Messages and config are cached, and history writes are batched, so joins stay lag-free even after a restart.
- **🌌 Folia Compatibility:** Uses `foliascheduler` for thread-safe execution on multi-threaded servers.
- **🎨 Full HEX & MiniMessage:** Hexadecimal colors, gradients, clickable links and hover text.
- **🌍 Multi-Language:** English, French, Spanish, German and Portuguese out of the box, every message is customizable.
- **📱 Geyser/Bedrock Support:** Detects Bedrock players (through the Floodgate API when installed).
- **🧩 Mod Detection:** Lists a player's mods through the plugin channels registered by their client.
- **📜 Client History (SQLite / MySQL):** Every join is saved. MySQL lets you share the history across your whole network.
- **🔎 Player Lookup:** `/cdetect lookup <player>` sums everything up (even offline): last client, joins, clients used, strikes.
- **📊 Stats Over Time:** Most used clients over a period (`/cdetect stats 7d`).
- **📤 CSV Export:** `/cdetect export history|stats [duration]` to analyze your data in a spreadsheet.
- **🔄 Client Change Alerts:** Get alerted when a player switches client between two logins or during a session.
- **📢 Notifications & Discord Embeds:** In-game, console and Discord alerts. Choose which fields each embed shows (mods, UUID, client...) and mention a role on important alerts. Each admin can toggle their own alerts.
- **⛔ Blacklist / Whitelist & Automated Actions:** Block forbidden clients **and mods**, or only allow specific clients, with custom actions (`KICK`, `BAN`, `COMMAND`, `MESSAGE`, `NOTIFY`).
- **🔨 LiteBans / LibertyBans / AdvancedBan Integration:** `BAN` actions use your punishment plugin (with reason and duration), or Paper's temporary bans in vanilla.
- **🕵️ Fake Brand Detection:** Catches clients lying about their brand: "vanilla" with mod channels, and the fake Lunar brands sent by LiquidBounce and ThunderHack.
- **🪧 Sign Probe (experimental):** Detects cheat clients that hide their brand and channels (Meteor, LiquidBounce, Aristois, BleachHack, Freecam, XRay...) by checking which mod translation keys the client knows. Includes a control key to tell "clean" from "protected" clients, keybind detection, a double check, periodic re-checks and automatic probes when Grim or Vulcan flags a player.
- **⚖️ Player Verdict:** One line per player (CLEAN / SUSPECT / CHEAT / PROTECTED) with the reasons, in `/cdetect info`, the GUI, Discord and PlaceholderAPI.
- **🙈 Hider Mods & New Channels:** Flags mods made to hide other mods (OpSec, ExploitPreventer...), alerts on channels never seen on your server, fake Geyser players and odd brands.
- **🏷️ Readable Mod Names:** Known legit mods are shown by name (Simple Voice Chat, Xaero's Minimap, Replay Mod...) instead of technical channel names.
- **🆕 Unknown Client Alerts:** The staff is warned the first time a client never seen on the server shows up (often a new cheat client).
- **🧪 Rule Tester:** `/cdetect test <brand> [mods...]` shows what your blacklist would do, without waiting for a player.
- **❓ Why Was This Player Flagged:** `/cdetect why <player>` shows the brand, channels, mods, probe result, verdict, risk score and every rule triggered this session.
- **🎯 Risk Score:** Small signals add up (`score: 5` on a rule); past the threshold the player becomes SUSPECT, even when no single rule was sure enough.
- **🔭 Rule Observation Mode:** `observe: true` (or `observe-until: "2026-12-31"`) on a rule: it alerts the staff without punishing, so you can check for false positives before enabling kicks.
- **📡 Remote Signatures:** New cheat clients, mods and probe keys downloaded from GitHub every 12 hours (rules containing `"@remote"`), without waiting for a plugin update. Keywords only, legit clients can never be targeted.
- **🪄 Automatic Probe on Suspicious Channels:** A vanilla brand with mod channels, or a channel rule that makes a player suspect, starts the sign probe on that player only.
- **🗓️ Discord Summary:** Daily or weekly embed: players, top clients, detections per rule, new mods seen.
- **🖥️ Web Dashboard:** Read-only page (token protected, localhost by default): online players with verdict and score, recent detections, client distribution, player profiles.
- **🔁 Repeat Offenders:** A player kicked X times in Y minutes (rejoining in a loop) automatically gets a harsher punishment.
- **📈 Graduated Punishments:** Warning, then kick, then ban: every strike is counted and has its own actions.
- **👀 Observe Mode & Grace Delay:** Test your blacklist without punishing anyone, and give players a few seconds (on-screen title) before a kick or ban.
- **🏷️ Configurable Client Names:** Aliases (`lunar` → `Lunar Client`) are set in the config, no update needed.
- **🔌 PlaceholderAPI Support:** Ready-to-use placeholders for scoreboards, TAB, holograms...
- **📋 Online Stats Dump:** Export statistics and connected players to `pastes.dev`.
- **🖱️ Admin GUI:** Teleport to, kick, copy the UUID, or browse the mods and history of any player.
- **🔄 Automatic Config Updates:** New options are added to your `config.yml` on update, your values are kept and a backup is saved.
- **🐞 Debug Mode:** `debug: true` logs everything (received brand, channels, actions) to help you report bugs.
- **🔔 Update Checker:** Checks every 6 hours and notifies admins with a clickable download link.

---

## 🛠️ Technical Specifications

| Feature | Details |
| :--- | :--- |
| **Java Version** | Java 21 |
| **Minecraft API** | Paper / Folia 1.17+ |
| **Supported Forks** | Paper, Folia, Canvas, Purpur, Pufferfish |
| **Proxy** | Velocity 3.4+, BungeeCord / Waterfall |
| **Fabric** | Minecraft 26.1 to 26.4 (one jar per version), Fabric API, Java 25 |
| **Shaded Dependencies** | `foliascheduler`, `fastboard`, `bStats`, `HikariCP` |
| **Optional Dependencies** | `PlaceholderAPI`, `Floodgate` |
| **Storage** | SQLite (default) or MySQL (HikariCP pool, batched writes) |
| **Ban Plugins** | LiteBans, LibertyBans, AdvancedBan, vanilla (Paper temp bans) or custom command |

---

## 💻 API & Developer Events

### 1. Custom event (`PlayerClientDetectEvent`)
Fired as soon as a player's client brand is resolved:

```java
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import santexfr.events.PlayerClientDetectEvent;

public class MyListener implements Listener {

    @EventHandler
    public void onClientDetect(PlayerClientDetectEvent event) {
        String player = event.getPlayer().getName();
        String brand = event.getClientBrand();
        boolean bedrock = event.isBedrock();

        System.out.println(player + " connected with " + brand + " (Bedrock: " + bedrock + ")");
    }
}
```

### 2. Client change & mods
```java
@EventHandler
public void onClientChange(PlayerClientChangeEvent event) {
    // event.getOldBrand(), event.getNewBrand()
    // event.isInGame(): true if changed during the session, false if since the last login
}

@EventHandler
public void onModsDetect(PlayerModsDetectEvent event) {
    List<String> mods = event.getMods(); // fired a few seconds after join
}
```

### 3. API methods
```java
import santexfr.api.ClientDetectorAPI;
import santexfr.ClientDetectorExtra;
import org.bukkit.entity.Player;
import java.util.List;
import java.util.Map;

// Get the API instance
ClientDetectorAPI api = ClientDetectorExtra.getApi();

// Check if a player is on Bedrock
boolean isBedrock = api.isBedrock(player);

// Get the client brand name
String brand = api.getClientBrand(player);

// Players using a specific client
List<Player> lunarPlayers = api.getPlayersByClientBrand("lunarclient:v1_20");

// Global connection statistics
Map<String, Integer> stats = api.getGlobalStats();

// Clean a complex brand name (uses brand-aliases from the config)
String cleanName = api.getBaseBrand("lunarclient:v1_20_4"); // Returns "Lunar Client"

// Detected mods of a player
List<String> mods = api.getMods(player);

// Client history (async, SQLite or MySQL)
if (api.isHistoryEnabled()) {
    api.getHistory("Notch", 10).thenAccept(entries -> entries.forEach(e ->
            System.out.println(e.brand() + " | Bedrock: " + e.bedrock() + " | " + e.time())));
}
```

---

## 🧩 Rule Engine

Every detection is a **rule** in `config.yml`: conditions (all must be true) and a consequence. Add your own without waiting for an update.

```yaml
rules:
  - name: "fake-vanilla"
    brand: ["regex:^(vanilla|minecraft)$"]   # keyword, or "regex:" for an exact match
    channels-any: ["*"]                     # channels-any / channels-all / channels-none, wildcard *
    verdict: suspect                        # clean | protected | suspect | cheat
    punish: false                           # true = run the blacklist actions
    reason: "Fake vanilla brand"
```

Other conditions: `brand-not` (whitelist), `no-channels`, `mods` (detected mods), `probe` (`detected`, `protected`, `clean`), `bedrock`. Test your rules with `/cdetect test <brand> [mods...]`. Configs from 1.4.0 are converted automatically (backup in `config.pre-rules.yml`).

Extra options on any rule:
- `score: 5`: risk points. When a player's total reaches `risk.threshold` (10 by default), they get `risk.verdict` (SUSPECT), and the blacklist actions too with `risk.punish: true`.
- `observe: true` or `observe-until: "2026-12-31"`: the rule only alerts (with an `[Observation]` tag), without verdict, punishment or score, until that date.
- `"@remote"` in `brand` or `mods`: adds the signatures downloaded from [`signatures.txt`](signatures.txt) (`signatures:` section). Only keywords are accepted, never regexes, and a keyword that would match a legit client (vanilla, fabric, lunar, feather...) is refused.

`/cdetect why <player>` explains a verdict: brand, channels, mods, probe, score, rules triggered (with `[observation]`, `[punishment]`, `[+points]`) and rules that match now without having fired.

### 🗓️ Discord summary & 🖥️ web dashboard
- `webhooks.summary`: daily or weekly embed on your webhook (players and top clients from the history, detections per rule, new mods). Counters are kept in `summary-data.properties`.
- `dashboard`: read-only web page. Enable it, then open `http://127.0.0.1:8765/?token=...` (token in `dashboard-token.txt`, created on first start, or `dashboard.token`). It listens on `127.0.0.1` by default. To reach it from outside, set `bind: "0.0.0.0"`, use a port your host gives you, and enable `dashboard.tls` (HTTPS with a self-signed certificate created on first start, the browser asks you to accept it once; or your own PKCS12 keystore). Works on Paper, Fabric, Velocity and BungeeCord.

---

## 🧵 Fabric (server mod)

Put the Fabric jar for your Minecraft version in your server's `mods/` folder, with Fabric API (Java 25): `ClientDetectorExtra-Fabric-26.1.jar`, `-26.2`, `-26.3` or `-26.4`. The universal jar includes the 26.4 one. The config is in `config/clientdetectorextra/`.
- Brand and channel detection, the same rules, verdicts, alerts and Discord webhooks.
- Punishments: `KICK`, `BAN`, `COMMAND`, `MESSAGE`, `NOTIFY`, repeat offenders and grace delay.
- Bans: `vanilla` (server ban list, durations supported), `proxy` (applied by ClientDetectorExtra on Velocity with the proxy's punishment plugin) or `custom`.
- Permissions through fabric-permissions-api (LuckPerms...) when installed, otherwise operator level.
- Commands: `/cdetect gui|probe|info|lookup|list|mods|history|strikes|stats|export|test|alerts|reload`.

History (MySQL), graduated punishments, `lookup`, `strikes`, `stats [duration]`, `export`, the sign probe (`/cdetect probe`), the GUI (`/cdetect gui`) and placeholders (Text Placeholder API: `%clientdetector:brand%`, `%clientdetector:verdict%`...) also work on Fabric.

---

## 🔗 BungeeCord / Waterfall

`ClientDetectorExtra-Bungee.jar` (or the universal jar) works like the Velocity version: same rules, alerts, punishments, MySQL history, ban relay, network alerts and shared verdict. Command: `/cdetectb` (alias `/cdetectv`). BungeeCord does not use MiniMessage natively, so messages are converted to classic color codes (hex colors are rounded to the 16 classic colors; clickable links are not kept).

---

## 🌐 Velocity (proxy)

Put `ClientDetectorExtra-Velocity.jar` (or the universal jar) in your Velocity `plugins/` folder:
- **Detection for the whole network**: brand, channels, rules, verdicts, alerts and Discord webhooks, once at the proxy.
- **Proxy punishments**: `KICK`, `BAN` (LiteBans, LibertyBans or AdvancedBan installed on the proxy), `COMMAND`, `MESSAGE`, `NOTIFY`, repeat offenders and grace delay.
- **Ban relay**: on your Paper servers, set `blacklist.ban.plugin: proxy` and their bans are applied by the proxy's punishment plugin, network-wide.
- **Network features** (set `network.enabled: true` on your Paper/Fabric servers): their alerts are relayed to the staff of the whole network (with the server name), and the verdict computed by the proxy follows the player to every server. `/cdetectv lookup` also shows the player's current server, client, verdict and mods.
- Commands: `/cdetectv info|lookup|list|mods|history|strikes|stats|export|test|alerts|reload` (permission `clientdetector.admin`).

History (MySQL, shareable with your Paper servers), graduated punishments, `lookup`, `strikes`, `stats [duration]` and `export` also work on the proxy. A proxy has no worlds or inventories, so there is no GUI or sign probe there.

---

## 📜 Commands & Permissions

| Command | Description | Permission |
| :--- | :--- | :--- |
| `/cdetect info <player>` | Shows the client and Bedrock status of a player | `clientdetector.admin` |
| `/cdetect lookup <player>` | Full profile of a player, even offline | `clientdetector.admin` |
| `/cdetect list <client>` | Lists online players using a client (`bedrock` supported) | `clientdetector.admin` |
| `/cdetect mods <player>` | Shows the detected mods of a player | `clientdetector.admin` |
| `/cdetect strikes <player> [reset]` | Shows or clears the strikes of a player | `clientdetector.admin` |
| `/cdetect probe <player>` | Runs the sign probe on a player and shows the result | `clientdetector.admin` |
| `/cdetect test <brand> [mods...]` | Shows which rules a client would trigger, without punishing anyone | `clientdetector.admin` |
| `/cdetect why <player>` | Why a player was flagged: brand, channels, mods, probe, verdict, risk score, rules triggered | `clientdetector.admin` |
| `/cdetect history <player>` | Shows the client history of a player | `clientdetector.admin` |
| `/cdetect gui` | Opens the interactive clients menu | `clientdetector.admin` |
| `/cdetect stats [duration]` | Client distribution, sorted. With a duration (`30m`, `24h`, `7d`, `2w`, `1y`), uses the history | `clientdetector.admin` |
| `/cdetect export <history\|stats> [duration]` | CSV export to `plugins/ClientDetectorExtra/exports/` | `clientdetector.admin` |
| `/cdetect alerts` | Toggles your own alerts | `clientdetector.admin` |
| `/cdetect dump` | Generates a `pastes.dev` report of the current stats | `clientdetector.admin` |
| `/cdetect reload` | Reloads the config, languages and reconnects the history database (no restart needed) | `clientdetector.admin` |

### Special permissions
- `clientdetector.admin`: Default permission for all admin commands (configurable with `permission` in `config.yml`).
- `clientdetector.bypass.blacklist`: Lets a player bypass the blacklist.
- `clientdetector.bypass.probe`: Skips the sign probe for a player.
- With `blacklist.admins-bypass: true`, every player with the admin permission skips rules, punishments and probes (handy to test cheat clients yourself).

---

## 🔌 Placeholders (PlaceholderAPI)

| Placeholder | Description |
| :--- | :--- |
| `%clientdetector_brand%` | Player's client |
| `%clientdetector_bedrock%` | Yes / No if the player is on Bedrock |
| `%clientdetector_mods%` | List of detected mods |
| `%clientdetector_mods_count%` | Number of detected mods |
| `%clientdetector_verdict%` | Verdict of the player (CLEAN, SUSPECT, CHEAT, PROTECTED) |
| `%clientdetector_count_<client>%` | Online players using this client (e.g. `%clientdetector_count_fabric%`) |
| `%clientdetector_clients_count%` | Number of different clients online |

---

## 🛠️ Building

1. Clone the repository.
2. Make sure **Java 25** (or newer) is installed. Gradle is downloaded automatically by the wrapper.
3. Run:
```bash
./gradlew build
```
The jars are in `paper/build/libs/` (Paper), `velocity/build/libs/` (Velocity), `fabric/versions/<version>/build/libs/` (Fabric), `bungee/build/libs/` (BungeeCord) and `universal/build/libs/` (works everywhere).

---

## 📂 Configuration (`config.yml`)

Messages are stored in `lang/` (`en`, `fr`, `es`, `de`, `pt`, select one with `language`). New options are added automatically to your `config.yml` when you update the plugin. They use the **MiniMessage** format: tags like `<gradient:#55ffff:#5555ff>`, HEX codes `<#FFFFFF>`, clickable links, etc.

```yaml
check-for-update: true
notify-console: true
notify-admin: true
permission: "clientdetector.admin"
# Detailed console logs (received brand, channels, actions...). Enable it to report a bug.
debug: false

# Message language: fr, en, es, de or pt (files in plugins/ClientDetectorExtra/lang/)
# An old "messages:" section here is still supported and overrides the language file.
language: en

# Client history + alert when a player changes client between two logins
history:
  enabled: true
  # sqlite (local file) or mysql (shared between several servers)
  storage: sqlite
  mysql:
    host: "localhost"
    port: 3306
    database: "minecraft"
    username: "root"
    password: ""
    ssl: false
    pool-size: 5 # Simultaneous MySQL connections (HikariCP)
  alert-on-change: true
  max-entries-shown: 10
  # Deletes history older than X days on startup (0 = never)
  retention-days: 90
  # Alerts the staff when a client never seen on this server shows up (often a new cheat client)
  alert-unknown-client: true

# Display names for clients (stats, GUI, API getBaseBrand).
# If the player's brand contains the keyword (left), the name (right) is used. The first match wins.
brand-aliases:
  lunar: "Lunar Client"
  fabric: "Fabric"
  forge: "Forge"
  geyser: "Bedrock Edition"
  bedrock: "Bedrock Edition"
  vanilla: "Vanilla"
  optifine: "OptiFine"
  labymod: "LabyMod"
  feather: "Feather Client"
  badlion: "Badlion Client"
  meteor: "Meteor Client"

# Advanced cheat client detection (techniques taken from open source anticheats)
detection:
  # Alerts the staff when a client registers a channel never seen on this server (often a new mod)
  alert-unknown-namespaces: true
  # Readable names of known legit mods ("namespace=Name"), shown instead of the technical name
  known-mods:
    - "lunar=Lunar Client"
    - "lunarclient=Lunar Client"
    - "apollo=Lunar Client"
    - "feather=Feather Client"
    - "labymod=LabyMod"
    - "labymod3=LabyMod"
    - "badlion=Badlion Client"
    - "essential=Essential"
    - "replaymod=Replay Mod"
    - "xaerominimap=Xaero's Minimap"
    - "xaeroworldmap=Xaero's World Map"
    - "voicechat=Simple Voice Chat"
    - "fabric=Fabric API"
    - "c=Fabric API"
    - "forge=Forge"
    - "fml=Forge"
    - "worldedit=WorldEdit CUI"
    - "journeymap=JourneyMap"
    - "jei=JEI"
    - "emi=EMI"
    - "modmenu=Mod Menu"
  # EXPERIMENTAL - Sign probe: sends an invisible sign with mod translation keys,
  # and checks if the client translates them (= mod installed). Detects clients with no channel or brand (Meteor, LiquidBounce...).
  # Paper 1.21.4+ required. Only works for mods with a language file, and some clients block the technique.
  # Closes the player's open screen during the probe. Permission to skip it: clientdetector.bypass.probe
  sign-probe:
    enabled: false
    delay-seconds: 5
    # Runs the probe again every X minutes (0 = only on join). Some players inject their cheat later
    recheck-minutes: 0
    # If the client doesn't reply or doesn't translate the control key, probe again before marking it PROTECTED
    double-check: true
    # Probe started automatically when a player's channels look wrong (vanilla brand with mod channels,
    # or a channel rule that makes them suspect), even if the probe is not enabled for everyone (enabled: false)
    on-suspicious-channels: true
    # Runs a probe when an anticheat flags the player (events are found automatically if they exist)
    on-anticheat-flag:
      enabled: true
      cooldown-minutes: 10
      events:
        - "ac.grim.grimac.api.events.FlagEvent"
        - "me.frep.vulcan.api.event.VulcanFlagEvent"
    # "translation.key=Mod name", or "keybind:key=Name" for mods detected through their keybind (Freecam, Wurst...)
    # Detected names are compared to blacklist.restricted-mods
    keys:
      - "key.meteor-client.open-gui=Meteor Client"
      - "key.category.meteor-client.meteor-client=Meteor Client"
      - "item.meteorplus.logo=Meteor+"
      - "modmenu.descriptionTranslation.meteorist=Meteorist"
      - "liquidbounce.module.killaura.name=LiquidBounce"
      - "descriptions.combat.aura=ThunderHack"
      - "keybind:key.wurst.zoom=Wurst"
      - "bleachhack.module.killaura=BleachHack"
      - "emc.module.killaura.name=Aristois"
      - "coffee.module.killaura.name=Coffee Client"
      - "addon.trouser-streak.name=Trouser Streak"
      - "addon.glazed.name=Glazed"
      - "key.ui-utils.restore_screen=Ui Utils"
      - "keybind:key.lumina.open_click_gui=Lumina"
      - "keybind:key.killaura=KillAura"
      - "keybind:key.freecam.toggle=Freecam"
      - "keybind:xray.config.toggle=XRay"
      - "xray.mod_name=XRay"
      - "keybind:key.xtoxray.toggle=XRay"
      - "keybind:key.chestesp.toggle=ChestESP"
      - "cracker.already=SeedCrackerX"
      - "settings.antiXrayMode=SeedCrackerX"
      - "key.wdl.startStop=World Downloader"
      - "swd.screen.config.title=World Downloader"
      - "keybind:key.autofish.open_gui=AutoFish"
      - "autoclicker-fabric.hud.holding=AutoClicker"
      - "keybind:key.auto-clicker_.toggle=AutoClicker"
      - "key.antiafk.toggle=AntiAFK"
      - "baritone.setting.allowBreak=Baritone"

# Mod detection through the channels registered by the client
mods:
  enabled: true
  # Namespaces ignored in /clientdetector mods
  ignored:
    - "minecraft"
    - "bungeecord"
    - "velocity"

webhooks:
  enabled: false # Set your URL then switch to true
  url: "https://discord.com/api/webhooks/..."
  alert-bedrock: true
  all-clients: true # If true, alerts for all connected clients
  alert-brands:
    - "forge"
    - "fabric"
  alert-client-change: true # Discord alert when a player changes client
  alert-blacklist: true # Discord alert when the blacklist is triggered (NOTIFY action)
  alert-unknown-client: true # Discord alert for a never seen client
  # Mention added to the chosen alerts, e.g. "<@&ROLE_ID>" or "@here" (empty = none)
  mention: ""
  mention-on:
    - "blacklist"
    - "unknown"
  # Summary posted to the webhook: players and clients (needs history), detections per rule, new mods
  summary:
    enabled: false
    interval: daily # daily or weekly
    hour: 9 # Hour it is sent (server time)
  embed:
    enabled: true # Embeds (colors, avatar, fields) instead of plain text
    avatar-url: "https://mc-heads.net/avatar/%player%/64" # Leave empty to hide the avatar
    colors:
      join: "#55FFFF"
      change: "#FFAA00"
      blacklist: "#FF5555"
      unknown: "#AA55FF"
    # Fields shown in each embed type, in order.
    # Available: player, uuid, client, bedrock, mods, mods-count
    # + change: old, new | blacklist: reason, strike | verdict
    fields:
      join: ["player", "client", "bedrock", "mods"]
      change: ["player", "old", "new"]
      blacklist: ["player", "reason", "strike", "mods"]
      unknown: ["player", "client", "mods"]

# Risk score: each rule can add points (score: 5). At the threshold, the player gets the chosen verdict,
# even if no single rule was sure enough to punish them.
risk:
  enabled: true
  threshold: 10
  verdict: suspect
  punish: false # true: apply the blacklist actions when the threshold is reached

# Cheat signatures downloaded from GitHub (new clients, mods, probe keys), without waiting for an update.
# They are added to the rules that contain "@remote". Keywords only, never a legit client.
signatures:
  enabled: true
  url: "https://raw.githubusercontent.com/SanTexFR/ClientDetectorExtra/main/signatures.txt"
  refresh-hours: 12

# Read-only web dashboard: online players, detections, clients, player profile.
# Token: dashboard-token.txt (created on first start) or "token" below. Open http://127.0.0.1:8765/?token=YOUR_TOKEN
# Keep bind on 127.0.0.1 and use an HTTPS reverse proxy to reach it from outside.
dashboard:
  enabled: false
  bind: "127.0.0.1"
  port: 8765
  token: ""
  # HTTPS: true creates a self-signed certificate on first start (the browser asks you to accept it once).
  # keystore/password: your own PKCS12 certificate (e.g. a converted Let's Encrypt one), leave empty otherwise.
  tls:
    enabled: false
    keystore: ""
    password: ""

# Detection rules: each rule has conditions (all must be true) and a consequence.
# Available conditions (all optional):
#   brand: ["keyword", "regex:^exact$"]   the brand contains a keyword, or matches the regex
#   brand-not: [...]                      the brand matches none of the patterns (to make a whitelist)
#   channels-any / channels-all / channels-none: ["fabric*"]   client channels (wildcard *)
#   no-channels: true                     the client registers no channel
#   mods: ["xray"]                        detected mods (channels + sign probe)
#   probe: detected | protected | clean   sign probe result
#   bedrock: true | false
# Consequence:
#   verdict: clean | protected | suspect | cheat
#   punish: true   applies the blacklist actions (actions, graduated punishments, repeat offenders)
#   alert: true    alerts the staff (when punish is false; with punish, the NOTIFY action alerts)
#   reason: "text shown in alerts and the verdict"
#   score: 5       risk points added to the player (see risk:)
#   observe: true  alert only (observation mention), no punishment or verdict; observe-until: "2026-12-31" until a date
# "@remote" in brand or mods adds the downloaded signatures (see signatures:)
# Test your rules with /cdetect test <brand> [mods...]
rules:
  - name: "cheat-clients"
    brand: ["meteor", "wurst", "cheat", "liquidbounce", "impact", "aristois", "future", "inertia", "sigma", "@remote"]
    verdict: cheat
    punish: true
    reason: "Cheat client"
  - name: "cheat-mods"
    mods: ["wurst", "meteor", "liquidbounce", "thunderhack", "aristois", "bleachhack", "coffee client", "lumina", "killaura", "xray", "chestesp", "trouser streak", "glazed", "ui utils", "@remote"]
    verdict: cheat
    punish: true
    reason: "Forbidden mod"
  # Whitelist: only these clients are allowed (disabled by default)
  - name: "whitelist"
    enabled: false
    brand-not: ["vanilla", "fabric", "forge", "lunarclient"]
    verdict: cheat
    punish: true
    reason: "Client not allowed"
  # A vanilla client registers no channel: "vanilla" with channels = fake brand
  - name: "fake-vanilla"
    brand: ["regex:^(vanilla|minecraft)$"]
    channels-any: ["*"]
    verdict: suspect
    score: 5
    reason: "Fake vanilla brand"
  # Hard-coded brands sent by cheat clients to imitate Lunar
  - name: "liquidbounce-spoof"
    brand: ["regex:^lunarclient:v2\\.21\\.33-2612$"]
    verdict: suspect
    score: 5
    reason: "Fake Lunar (LiquidBounce)"
  - name: "thunderhack-spoof"
    brand: ["regex:^lunarclient:1\\.20\\.(4|1)$"]
    verdict: suspect
    score: 5
    reason: "Fake Lunar (ThunderHack)"
  - name: "cheatbreaker-spoof"
    brand: ["regex:^CB$"]
    verdict: suspect
    score: 5
    reason: "Fake CheatBreaker"
  # A Lunar/Feather brand without its channels (disabled: test first, risk of false positives)
  - name: "fake-lunar"
    enabled: false
    brand: ["lunarclient"]
    channels-none: ["lunar*", "apollo*"]
    verdict: suspect
    reason: "Fake Lunar (no Lunar channel)"
  - name: "fake-feather"
    enabled: false
    brand: ["feather"]
    channels-none: ["feather*"]
    verdict: suspect
    reason: "Fake Feather (no Feather channel)"
  - name: "fake-geyser"
    brand: ["geyser"]
    bedrock: false
    verdict: suspect
    score: 5
    reason: "Fake Geyser player"
  - name: "blank-brand"
    brand: ["regex:^$"]
    verdict: suspect
    score: 3
    reason: "Empty brand"
  - name: "vanilla-variant"
    brand: ["vanilla"]
    brand-not: ["regex:^vanilla$"]
    verdict: suspect
    score: 3
    reason: "Odd vanilla variant"
  # Mods made to hide other mods
  - name: "hider-mods"
    mods: ["opsec", "exploitpreventer", "noexploit"]
    verdict: suspect
    score: 5
    reason: "Hider mod"
  # Client blocking the sign probe (only when the probe is enabled)
  - name: "probe-protected"
    probe: protected
    verdict: protected
    score: 4
    alert: false
    reason: "Blocks the sign probe"

blacklist:
  enabled: true
  # true: only alerts the staff, without applying any punishment (to test your config)
  observe-only: false
  # true: players with the admin permission skip rules, punishments and probes (to test cheat clients yourself)
  admins-bypass: false
  # Seconds shown on the player's screen before a KICK or a BAN (0 = instant)
  kick-delay-seconds: 5
  # Command used by the BAN action
  ban:
    # auto (LiteBans > LibertyBans > AdvancedBan > vanilla), litebans, libertybans, advancedban, vanilla or custom
    plugin: auto
    # Default duration (e.g. 7d, 12h). Empty = permanent. Vanilla /ban doesn't support durations.
    # An action can have its own duration: "BAN:7d:reason"
    duration: ""
    # Only used with plugin: custom
    custom-command: "ban %player% %reason%"
    custom-temp-command: "tempban %player% %duration% %reason%"
  # Automatic punishment if a player gets kicked X times in Y minutes (rejoining in a loop)
  repeat-offender:
    enabled: true
    kicks: 3
    within-minutes: 10
    actions:
      - "NOTIFY"
      - "BAN:1d:Repeatedly rejoining with an unauthorized client"
  # Actions triggered when a client or a mod is punished (when graduated punishments are disabled).
  # Available types: KICK, BAN, COMMAND, MESSAGE (message to the player), NOTIFY
  # Variables: %player%, %brand%
  actions:
    - "NOTIFY" # Alerts in-game admins
    - "KICK:<red>Modified clients are not allowed on this server!"
    # - "COMMAND:kick %player% Forbidden client"
    # - "BAN:Cheating (Forbidden Client)"
  # Graduated punishments: strikes are counted (history required) and each step has its own actions.
  # After the last step, the last one keeps applying. Extra variable: %strike%
  graduated:
    enabled: false
    window-days: 30 # Older strikes no longer count
    steps:
      1:
        - "NOTIFY"
        - "MESSAGE:<red>Warning: your client (%brand%) is not allowed. Next time: kick."
      2:
        - "NOTIFY"
        - "KICK:<red>Unauthorized client (strike #%strike%)"
      3:
        - "NOTIFY"
        - "BAN:Unauthorized client (strike #%strike%)"
```

---

## 📊 Statistics

[![bStats](https://bstats.org/signatures/bukkit/ClientDetectorExtra.svg)](https://bstats.org/plugin/bukkit/ClientDetectorExtra/30634)
