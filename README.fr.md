# 🛡️ ClientDetectorExtra

🇬🇧 [English](README.md) | 🇫🇷 **Français**

**ClientDetectorExtra** est un plugin de détection de clients (brands) haute performance, conçu pour les serveurs Minecraft modernes. Il permet d'identifier précisément quel client (Lunar, Forge, Fabric, etc.) tes joueurs utilisent, tout en supportant les joueurs Bedrock via Geyser.

---

## 🚀 Caractéristiques

- **⚡ Performance Extrême :** Système de mise en cache (`msgCache`) pour éviter les lectures de fichiers répétitives.
- **🌌 Compatibilité Folia :** Utilise `foliascheduler` pour une exécution thread-safe sur les serveurs multithreadés.
- **🎨 Full HEX & MiniMessage :** Support complet des couleurs Hexadécimales, des dégradés (gradients) et des styles modernes.
- **📱 Support Geyser/Bedrock :** Détecte automatiquement si un joueur provient de l'édition Bedrock (via l'API Floodgate si elle est installée).
- **📢 Notifications & Embeds Discord :** Alertes en jeu, console et Discord. Tu choisis les champs de chaque embed (mods, UUID, client...) et tu peux mentionner un rôle sur les alertes importantes. Chaque admin peut couper ses propres alertes.
- **⛔ Blacklist / Whitelist & Actions Automatiques :** Blocage de clients **et de mods** non autorisés, ou autorisation de certains clients uniquement, avec sanctions personnalisées (`KICK`, `BAN`, `COMMAND`, `MESSAGE`, `NOTIFY`).
- **🔨 Intégration LiteBans / LibertyBans / AdvancedBan :** Les actions `BAN` passent par ton plugin de sanctions (avec raison et durée), ou par les bans temporaires de Paper en vanilla.
- **🕵️ Détection des faux brands :** Repère les clients qui mentent sur leur brand : « vanilla » avec des canaux de mods, et les faux brands Lunar envoyés par LiquidBounce et ThunderHack.
- **🪧 Sonde par panneau (expérimental) :** Détecte les clients de triche qui cachent leur brand et leurs canaux (Meteor, LiquidBounce, Aristois, BleachHack, Freecam, XRay...) en vérifiant quelles clés de traduction de mods le client connaît. Avec une clé de contrôle pour distinguer un client « clean » d'un client « protégé », la détection par touche, une double vérification, des re-vérifications régulières et une sonde automatique quand Grim ou Vulcan signale un joueur.
- **⚖️ Verdict par joueur :** Une ligne par joueur (CLEAN / SUSPECT / TRICHE / PROTÉGÉ) avec les raisons, dans `/cdetect info`, le GUI, Discord et PlaceholderAPI.
- **🙈 Mods masqueurs & nouveaux canaux :** Signale les mods faits pour cacher les autres (OpSec, ExploitPreventer...), les canaux jamais vus sur le serveur, les faux joueurs Geyser et les brands bizarres.
- **🏷️ Noms de mods lisibles :** Les mods légitimes connus sont affichés par leur nom (Simple Voice Chat, Xaero's Minimap, Replay Mod...) au lieu du nom technique.
- **🆕 Alerte client inconnu :** Le staff est prévenu la première fois qu'un client jamais vu sur le serveur apparaît (souvent un nouveau client de triche).
- **🧪 Testeur de règles :** `/cdetect test <brand> [mods...]` montre ce que ta blacklist ferait, sans attendre qu'un joueur se connecte.
- **❓ Pourquoi ce joueur est signalé :** `/cdetect why <joueur>` affiche le brand, les canaux, les mods, la sonde, le verdict, le score de risque et toutes les règles déclenchées pendant la session.
- **🎯 Score de risque :** les petits signaux s'additionnent (`score: 5` sur une règle) ; au-delà du seuil, le joueur devient SUSPECT, même si aucune règle seule n'était assez sûre.
- **🔭 Mode observation par règle :** `observe: true` (ou `observe-until: "2026-12-31"`) sur une règle : elle prévient le staff sans sanctionner, pour vérifier les faux positifs avant d'activer les kicks.
- **📡 Signatures distantes :** nouveaux clients de triche, mods et clés de sonde téléchargés depuis GitHub toutes les 12 heures (règles qui contiennent `"@remote"`), sans attendre une mise à jour. Uniquement des mots-clés, un client légitime ne peut jamais être visé.
- **🪄 Sonde automatique sur canaux suspects :** un brand vanilla avec des canaux de mods, ou une règle de canaux qui rend un joueur suspect, lance la sonde par panneau sur ce joueur uniquement.
- **🗓️ Résumé Discord :** embed quotidien ou hebdomadaire : joueurs, clients les plus utilisés, détections par règle, nouveaux mods vus.
- **🖥️ Tableau de bord web :** page en lecture seule (protégée par jeton, sur localhost par défaut) : joueurs connectés avec verdict et score, dernières détections, répartition des clients, fiches joueurs.
- **🔁 Récidive :** Un joueur kick X fois en Y minutes (qui se reconnecte en boucle) reçoit automatiquement une sanction plus lourde.
- **📈 Sanctions graduées :** Avertissement, puis kick, puis ban : chaque infraction est comptée et a ses propres actions.
- **👀 Mode observation & délai de grâce :** Teste ta blacklist sans sanctionner personne, et laisse quelques secondes au joueur (titre à l'écran) avant un kick ou un ban.
- **📋 Export de Rapport (Dump) :** Génération rapide de rapports de données en ligne via l'API `pastes.dev`.
- **📜 Historique des clients (SQLite / MySQL) :** Chaque connexion est enregistrée, consultable avec `/cdetect history <joueur>`. MySQL permet de partager l'historique entre plusieurs serveurs.
- **📊 Stats sur la durée :** Clients les plus utilisés sur une période (`/cdetect stats 7d`).
- **🔎 Fiche joueur :** `/cdetect lookup <joueur>` résume tout (même hors ligne) : dernier client, connexions, clients utilisés, infractions.
- **📤 Export CSV :** `/cdetect export history|stats [durée]` pour analyser tes données dans un tableur.
- **🏷️ Noms de clients configurables :** Les alias (`lunar` → `Lunar Client`) se règlent dans la config, sans attendre de mise à jour.
- **🔄 Alerte de changement de client :** Prévient le staff (jeu, console, Discord) quand un joueur change de client entre deux connexions ou en pleine partie.
- **🧩 Détection des mods :** Liste les mods d'un joueur grâce aux canaux enregistrés par son client.
- **🔌 PlaceholderAPI :** Placeholders prêts à l'emploi pour tes scoreboards, TAB, etc.
- **🌍 Multi-langue :** Français, anglais, espagnol, allemand et portugais (`lang/`), entièrement personnalisables.
- **🔄 Mise à jour automatique de la config :** Les nouvelles options sont ajoutées à ton `config.yml` lors d'une mise à jour, tes valeurs sont conservées et une sauvegarde est créée.
- **🐞 Mode debug :** `debug: true` affiche tout dans la console (brand reçu, canaux, actions) pour signaler un bug facilement.
- **🔔 Mises à jour automatiques :** Vérification toutes les 6h et notification cliquable aux administrateurs.

---

## 🛠️ Spécifications Techniques

| Caractéristique | Détails |
| :--- | :--- |
| **Version Java** | Java 21 |
| **API Minecraft** | Paper / Folia 1.17+ |
| **Forks Supportés** | Paper, Folia, Canvas, Purpur, Pufferfish |
| **Proxy** | Velocity 3.4+, BungeeCord / Waterfall |
| **Fabric** | Minecraft 26.1 à 26.4 (un jar par version), Fabric API, Java 25 |
| **Dépendances Shaded** | `foliascheduler`, `fastboard`, `bStats`, `HikariCP` |
| **Dépendances Optionnelles** | `PlaceholderAPI`, `Floodgate` |
| **Stockage** | SQLite (par défaut) ou MySQL (pool HikariCP, écritures groupées) |
| **Plugins de ban** | LiteBans, LibertyBans, AdvancedBan, vanilla (bans temporaires Paper) ou commande personnalisée |

---

## 💻 Utilisation de l'API & Événements

Si vous êtes un développeur, vous pouvez facilement intégrer **ClientDetectorExtra** à votre propre plugin.

### 1. Événement personnalisé (`PlayerClientDetectEvent`)
Déclenché dès que le client d'un joueur est identifié par le serveur :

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

        System.out.println(player + " s'est connecté avec " + brand + " (Bedrock: " + bedrock + ")");
    }
}
```

### 2. Changement de client & mods
```java
@EventHandler
public void onClientChange(PlayerClientChangeEvent event) {
    // event.getOldBrand(), event.getNewBrand()
    // event.isInGame() : true si changé en pleine partie, false si depuis la dernière connexion
}

@EventHandler
public void onModsDetect(PlayerModsDetectEvent event) {
    List<String> mods = event.getMods(); // déclenché quelques secondes après la connexion
}
```

### 3. Méthodes de l'API
```java
import santexfr.api.ClientDetectorAPI;
import santexfr.ClientDetectorExtra;
import org.bukkit.entity.Player;
import java.util.List;
import java.util.Map;

// Récupérer l'instance de l'API
ClientDetectorAPI api = ClientDetectorExtra.getApi();

// Vérifier si un joueur est sur Bedrock
boolean isBedrock = api.isBedrock(player);

// Récupérer le nom du client (Brand)
String brand = api.getClientBrand(player);

// Récupérer la liste des joueurs utilisant un client spécifique
List<Player> lunarPlayers = api.getPlayersByClientBrand("lunarclient:v1_20");

// Obtenir les statistiques globales de connexion
Map<String, Integer> stats = api.getGlobalStats();
stats.forEach((brandName, count) -> {
    System.out.println("Client: " + brandName + " | Connectés: " + count);
});

// Nettoyer un nom de client complexe
String cleanName = api.getBaseBrand("lunarclient:v1_20_4"); // Retourne "Lunar Client"

// Récupérer les mods détectés d'un joueur
List<String> mods = api.getMods(player);

// Lire l'historique des clients (async, SQLite ou MySQL)
if (api.isHistoryEnabled()) {
    api.getHistory("Notch", 10).thenAccept(entries -> entries.forEach(e ->
            System.out.println(e.brand() + " | Bedrock: " + e.bedrock() + " | " + e.time())));
}
```

---

## 🧩 Moteur de règles

Chaque détection est une **règle** dans `config.yml` : des conditions (toutes doivent être vraies) et une conséquence. Tu peux ajouter les tiennes sans attendre de mise à jour.

```yaml
rules:
  - name: "fake-vanilla"
    brand: ["regex:^(vanilla|minecraft)$"]   # mot-clé, ou "regex:" pour une correspondance exacte
    channels-any: ["*"]                     # channels-any / channels-all / channels-none, joker *
    verdict: suspect                        # clean | protected | suspect | cheat
    punish: false                           # true = applique les actions de la blacklist
    reason: "Faux brand vanilla"
```

Autres conditions : `brand-not` (whitelist), `no-channels`, `mods` (mods détectés), `probe` (`detected`, `protected`, `clean`), `bedrock`. Teste tes règles avec `/cdetect test <brand> [mods...]`. Les configs de la 1.4.0 sont converties automatiquement (sauvegarde dans `config.pre-rules.yml`).

Options supplémentaires sur chaque règle :
- `score: 5` : points de risque. Quand le total d'un joueur atteint `risk.threshold` (10 par défaut), il prend le verdict `risk.verdict` (SUSPECT), et les actions de la blacklist avec `risk.punish: true`.
- `observe: true` ou `observe-until: "2026-12-31"` : la règle ne fait qu'alerter (avec la mention `[Observation]`), sans verdict, sanction ni score, jusqu'à cette date.
- `"@remote"` dans `brand` ou `mods` : ajoute les signatures téléchargées depuis [`signatures.txt`](signatures.txt) (section `signatures:`). Seuls des mots-clés sont acceptés, jamais de regex, et un mot-clé qui toucherait un client légitime (vanilla, fabric, lunar, feather...) est refusé.

`/cdetect why <joueur>` explique un verdict : brand, canaux, mods, sonde, score, règles déclenchées (avec `[observation]`, `[sanction]`, `[+points]`) et règles qui correspondent maintenant sans s'être déclenchées.

### 🗓️ Résumé Discord & 🖥️ tableau de bord web
- `webhooks.summary` : embed quotidien ou hebdomadaire sur ton webhook (joueurs et clients les plus utilisés depuis l'historique, détections par règle, nouveaux mods). Les compteurs sont gardés dans `summary-data.properties`.
- `dashboard` : page web en lecture seule. Active-la puis ouvre `http://127.0.0.1:8765/?token=...` (jeton dans `dashboard-token.txt`, créé au premier lancement, ou `dashboard.token`). Elle écoute sur `127.0.0.1` par défaut. Pour y accéder de l'extérieur, mets `bind: "0.0.0.0"`, un port que ton hébergeur t'attribue, et active `dashboard.tls` (HTTPS avec un certificat auto-signé créé au premier lancement, le navigateur demande de l'accepter une fois ; ou ton propre keystore PKCS12). Marche sur Paper, Fabric, Velocity et BungeeCord.

---

## 🧵 Fabric (mod serveur)

Mets le jar Fabric de ta version de Minecraft dans le dossier `mods/` de ton serveur, avec Fabric API (Java 25) : `ClientDetectorExtra-Fabric-26.1.jar`, `-26.2`, `-26.3` ou `-26.4`. Le jar universel contient celui de la 26.4. La config est dans `config/clientdetectorextra/`.
- Détection du brand et des canaux, les mêmes règles, verdicts, alertes et webhooks Discord.
- Sanctions : `KICK`, `BAN`, `COMMAND`, `MESSAGE`, `NOTIFY`, récidive et délai de grâce.
- Bans : `vanilla` (liste de bans du serveur, durées gérées), `proxy` (appliqué par ClientDetectorExtra sur Velocity avec le plugin de sanctions du proxy) ou `custom`.
- Permissions via fabric-permissions-api (LuckPerms...) s'il est installé, sinon le niveau d'opérateur.
- Commandes : `/cdetect gui|probe|info|lookup|list|mods|history|strikes|stats|export|test|alerts|reload`.

L'historique (MySQL), les sanctions graduées, `lookup`, `strikes`, `stats [durée]`, `export`, la sonde par panneau (`/cdetect probe`), le GUI (`/cdetect gui`) et les placeholders (Text Placeholder API : `%clientdetector:brand%`, `%clientdetector:verdict%`...) marchent aussi sur Fabric.

---

## 🔗 BungeeCord / Waterfall

`ClientDetectorExtra-Bungee.jar` (ou le jar universel) fonctionne comme la version Velocity : mêmes règles, alertes, sanctions, historique MySQL, relais des bans, alertes réseau et verdict partagé. Commande : `/cdetectb` (alias `/cdetectv`). BungeeCord ne gère pas MiniMessage nativement : les messages sont convertis en codes couleur classiques (les couleurs hexadécimales sont arrondies aux 16 couleurs classiques, les liens cliquables ne sont pas conservés).

---

## 🌐 Velocity (proxy)

Mets `ClientDetectorExtra-Velocity.jar` (ou le jar universel) dans le dossier `plugins/` de ton Velocity :
- **Détection pour tout le réseau** : brand, canaux, règles, verdicts, alertes et webhooks Discord, une seule fois au niveau du proxy.
- **Sanctions sur le proxy** : `KICK`, `BAN` (LiteBans, LibertyBans ou AdvancedBan installé sur le proxy), `COMMAND`, `MESSAGE`, `NOTIFY`, récidive et délai de grâce.
- **Relais des bans** : sur tes serveurs Paper, mets `blacklist.ban.plugin: proxy` et leurs bans sont appliqués par le plugin de sanctions du proxy, sur tout le réseau.
- **Fonctions réseau** (mets `network.enabled: true` sur tes serveurs Paper/Fabric) : leurs alertes sont relayées au staff de tout le réseau (avec le nom du serveur), et le verdict calculé par le proxy suit le joueur sur chaque serveur. `/cdetectv lookup` affiche aussi le serveur actuel du joueur, son client, son verdict et ses mods.
- Commandes : `/cdetectv info|lookup|list|mods|history|strikes|stats|export|test|alerts|reload` (permission `clientdetector.admin`).

L'historique (MySQL, partageable avec tes serveurs Paper), les sanctions graduées, `lookup`, `strikes`, `stats [durée]` et `export` marchent aussi sur le proxy. Un proxy n'a ni monde ni inventaires : pas de GUI ni de sonde par panneau dessus.

---

## 📜 Commandes & Permissions

| Commande | Description | Permission |
| :--- | :--- | :--- |
| `/cdetect info <joueur>` | Affiche le client et le statut Bedrock d'un joueur | `clientdetector.admin` |
| `/cdetect list <client>` | Liste les joueurs connectés utilisant un client (`bedrock` supporté) | `clientdetector.admin` |
| `/cdetect mods <joueur>` | Affiche les mods détectés d'un joueur | `clientdetector.admin` |
| `/cdetect lookup <joueur>` | Fiche complète d'un joueur, même hors ligne | `clientdetector.admin` |
| `/cdetect export <history\|stats> [durée]` | Exporte l'historique ou les stats en CSV (`plugins/ClientDetectorExtra/exports/`) | `clientdetector.admin` |
| `/cdetect strikes <joueur> [reset]` | Affiche ou efface les infractions d'un joueur | `clientdetector.admin` |
| `/cdetect probe <joueur>` | Lance la sonde par panneau sur un joueur et affiche le résultat | `clientdetector.admin` |
| `/cdetect test <brand> [mods...]` | Montre quelles règles un client déclencherait, sans sanctionner personne | `clientdetector.admin` |
| `/cdetect why <joueur>` | Pourquoi un joueur est signalé : brand, canaux, mods, sonde, verdict, score de risque, règles déclenchées | `clientdetector.admin` |
| `/cdetect history <joueur>` | Affiche l'historique des clients d'un joueur | `clientdetector.admin` |
| `/cdetect gui` | Ouvre le menu interactif répertoriant les clients actifs | `clientdetector.admin` |
| `/cdetect stats [durée]` | Répartition en % des clients, triée. Avec une durée (`30m`, `24h`, `7d`, `2w`, `1y`), utilise l'historique | `clientdetector.admin` |
| `/cdetect alerts` | Active/désactive tes propres alertes | `clientdetector.admin` |
| `/cdetect dump` | Génère un rapport `pastes.dev` des statistiques actuelles | `clientdetector.admin` |
| `/cdetect reload` | Recharge la config, les langues et reconnecte la base de l'historique (sans redémarrage) | `clientdetector.admin` |

### Permissions spéciales :
- `clientdetector.admin` : Donnée par défaut pour toutes les commandes d'administration.
- `clientdetector.bypass.blacklist` : Permet à un joueur de contourner les sanctions de la blacklist.
- `clientdetector.bypass.probe` : Exclut un joueur de la sonde par panneau.
- Avec `blacklist.admins-bypass: true`, tous les joueurs qui ont la permission admin échappent aux règles, sanctions et sondes (pratique pour tester des clients de triche toi-même).

> 💡 La permission admin est configurable via l'option `permission` du `config.yml`.

---

## 🔌 Placeholders (PlaceholderAPI)

| Placeholder | Description |
| :--- | :--- |
| `%clientdetector_brand%` | Client du joueur |
| `%clientdetector_bedrock%` | Oui / Non selon si le joueur est sur Bedrock |
| `%clientdetector_mods%` | Liste des mods détectés |
| `%clientdetector_mods_count%` | Nombre de mods détectés |
| `%clientdetector_verdict%` | Verdict du joueur (CLEAN, SUSPECT, TRICHE, PROTÉGÉ) |
| `%clientdetector_count_<client>%` | Nombre de joueurs connectés avec ce client (ex : `%clientdetector_count_fabric%`) |
| `%clientdetector_clients_count%` | Nombre de clients différents connectés |

---

## 🛠️ Compilation

Pour compiler le projet vous-même :
1. Clonez le dépôt.
2. Assurez-vous d'avoir **Java 25** (ou plus récent) installé. Gradle est téléchargé automatiquement par le wrapper.
3. Exécutez la commande suivante :
```bash
./gradlew build
```
Les jars sont dans `paper/build/libs/` (Paper), `velocity/build/libs/` (Velocity), `fabric/versions/<version>/build/libs/` (Fabric), `bungee/build/libs/` (BungeeCord) et `universal/build/libs/` (compatible partout).

---

## 📂 Configuration (`config.yml`)

Les messages se trouvent dans `lang/fr.yml` et `lang/en.yml` (choisis avec `language`). Ils utilisent le format **MiniMessage** : balises comme `<gradient:#55ffff:#5555ff>`, codes HEX `<#FFFFFF>`, liens cliquables, etc.

```yaml
check-for-update: true
notify-console: true
notify-admin: true
permission: "clientdetector.admin"
# Logs détaillés dans la console (brand reçu, canaux, actions...). À activer pour signaler un bug.
debug: false

# Langue des messages : fr, en, es, de ou pt (fichiers dans plugins/ClientDetectorExtra/lang/)
# Une ancienne section "messages:" ici reste prise en compte et surcharge le fichier de langue.
language: fr

# Historique des clients (SQLite) + alerte quand un joueur change de client entre deux connexions
history:
  enabled: true
  # sqlite (fichier local) ou mysql (partagé entre plusieurs serveurs)
  storage: sqlite
  mysql:
    host: "localhost"
    port: 3306
    database: "minecraft"
    username: "root"
    password: ""
    ssl: false
    pool-size: 5 # Connexions MySQL simultanées (HikariCP)
  alert-on-change: true
  max-entries-shown: 10
  # Supprime au démarrage l'historique plus vieux que X jours (0 = jamais)
  retention-days: 90
  # Prévient le staff quand un client jamais vu sur le serveur apparaît (souvent un nouveau client de triche)
  alert-unknown-client: true

# Noms affichés pour les clients (stats, GUI, API getBaseBrand).
# Si le brand du joueur contient le mot-clé (à gauche), le nom à droite est utilisé. Le premier qui correspond gagne.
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

# Détection avancée des clients de triche (techniques issues d'anticheats open source)
detection:
  # Prévient le staff quand un client enregistre un canal jamais vu sur le serveur (souvent un nouveau mod)
  alert-unknown-namespaces: true
  # Noms lisibles des mods légitimes connus ("namespace=Nom"), affichés à la place du nom technique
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
  # EXPÉRIMENTAL - Sonde par panneau : envoie un panneau invisible avec des clés de traduction de mods,
  # et regarde si le client les traduit (= mod installé). Détecte des clients sans canal ni brand (Meteor, LiquidBounce...).
  # Paper 1.21.4+ requis. Ne marche que pour les mods qui ont un fichier de langue, et certains clients bloquent la technique.
  # Ferme l'écran ouvert du joueur au moment de la sonde. Permission pour l'éviter : clientdetector.bypass.probe
  sign-probe:
    enabled: false
    delay-seconds: 5
    # Relance la sonde toutes les X minutes (0 = seulement à la connexion). Certains joueurs injectent leur cheat plus tard
    recheck-minutes: 0
    # Si le client ne répond pas ou ne traduit pas la clé de contrôle, on refait une sonde avant de le marquer PROTÉGÉ
    double-check: true
    # Sonde lancée automatiquement quand les canaux d'un joueur sont douteux (brand vanilla avec des canaux de mods,
    # ou règle de canaux qui le rend suspect), même si la sonde n'est pas activée pour tout le monde (enabled: false)
    on-suspicious-channels: true
    # Lance une sonde quand un anticheat signale le joueur (événements trouvés automatiquement s'ils existent)
    on-anticheat-flag:
      enabled: true
      cooldown-minutes: 10
      events:
        - "ac.grim.grimac.api.events.FlagEvent"
        - "me.frep.vulcan.api.event.VulcanFlagEvent"
    # "clé.de.traduction=Nom du mod", ou "keybind:clé=Nom" pour les mods détectés par leur touche (Freecam, Wurst...)
    # Les noms détectés sont comparés à blacklist.restricted-mods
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

# Détection des mods via les canaux enregistrés par le client
mods:
  enabled: true
  # Espaces de noms ignorés dans /clientdetector mods
  ignored:
    - "minecraft"
    - "bungeecord"
    - "velocity"

webhooks:
  enabled: false # Mets ton URL puis passe à true
  url: "https://discord.com/api/webhooks/..."
  alert-bedrock: true
  all-clients: true # Si true, ignore la liste et alerte pour tout le monde
  alert-brands:
    - "forge"
    - "fabric"
  alert-client-change: true # Alerte Discord quand un joueur change de client
  alert-blacklist: true # Alerte Discord quand la blacklist se déclenche (action NOTIFY)
  alert-unknown-client: true # Alerte Discord pour un client jamais vu
  # Mention ajoutée aux alertes choisies, ex : "<@&ID_DU_ROLE>" ou "@here" (vide = aucune)
  mention: ""
  mention-on:
    - "blacklist"
    - "unknown"
  # Résumé envoyé sur le webhook : joueurs et clients (historique requis), détections par règle, nouveaux mods
  summary:
    enabled: false
    interval: daily # daily (chaque jour) ou weekly (chaque semaine)
    hour: 9 # Heure d'envoi (heure du serveur)
  embed:
    enabled: true # Messages en embed (couleurs, avatar, champs) au lieu de texte brut
    avatar-url: "https://mc-heads.net/avatar/%player%/64" # Laisse vide pour ne pas afficher d'avatar
    colors:
      join: "#55FFFF"
      change: "#FFAA00"
      blacklist: "#FF5555"
      unknown: "#AA55FF"
    # Champs affichés dans chaque type d'embed, dans l'ordre.
    # Disponibles : player, uuid, client, bedrock, mods, mods-count
    # + change : old, new | blacklist : reason, strike | verdict
    fields:
      join: ["player", "client", "bedrock", "mods"]
      change: ["player", "old", "new"]
      blacklist: ["player", "reason", "strike", "mods"]
      unknown: ["player", "client", "mods"]

# Score de risque : chaque règle peut ajouter des points (score: 5). Au seuil, le joueur prend le verdict choisi,
# même si aucune règle seule n'était assez sûre pour le sanctionner.
risk:
  enabled: true
  threshold: 10
  verdict: suspect
  punish: false # true : applique les actions de la blacklist au passage du seuil

# Signatures de triche téléchargées depuis GitHub (nouveaux clients, mods, clés de sonde), sans attendre une mise à jour.
# Elles s'ajoutent aux règles qui contiennent "@remote". Ce ne sont que des mots-clés, jamais un client légitime.
signatures:
  enabled: true
  url: "https://raw.githubusercontent.com/SanTexFR/ClientDetectorExtra/main/signatures.txt"
  refresh-hours: 12

# Tableau de bord web en lecture seule : joueurs connectés, détections, clients, fiche joueur.
# Jeton : dashboard-token.txt (créé au premier lancement) ou "token" ci-dessous. Ouvre http://127.0.0.1:8765/?token=TON_JETON
# Garde bind sur 127.0.0.1 et passe par un proxy HTTPS pour y accéder depuis l'extérieur.
dashboard:
  enabled: false
  bind: "127.0.0.1"
  port: 8765
  token: ""
  # HTTPS : true crée un certificat auto-signé au premier lancement (le navigateur demande de l'accepter une fois).
  # keystore/password : ton propre certificat au format PKCS12 (ex : Let's Encrypt converti), laisse vide sinon.
  tls:
    enabled: false
    keystore: ""
    password: ""

# Règles de détection : chaque règle a des conditions (toutes doivent être vraies) et une conséquence.
# Conditions disponibles (toutes optionnelles) :
#   brand: ["mot-clé", "regex:^exact$"]   le brand contient un mot-clé, ou correspond à la regex
#   brand-not: [...]                      le brand ne correspond à aucun motif (pour faire une whitelist)
#   channels-any / channels-all / channels-none: ["fabric*"]   canaux du client (joker *)
#   no-channels: true                     le client n'enregistre aucun canal
#   mods: ["xray"]                        mods détectés (canaux + sonde par panneau)
#   probe: detected | protected | clean   résultat de la sonde par panneau
#   bedrock: true | false
# Conséquence :
#   verdict: clean | protected | suspect | cheat
#   punish: true   applique les actions de la blacklist (actions, sanctions graduées, récidive)
#   alert: true    prévient le staff (si punish est false ; avec punish, c'est l'action NOTIFY qui prévient)
#   reason: "texte affiché dans les alertes et le verdict"
#   score: 5       points de risque ajoutés au joueur (voir risk:)
#   observe: true  alerte seulement (mention observation), sans sanction ni verdict ; observe-until: "2026-12-31" jusqu'à une date
# "@remote" dans brand ou mods ajoute les signatures téléchargées (voir signatures:)
# Teste tes règles avec /cdetect test <brand> [mods...]
rules:
  - name: "cheat-clients"
    brand: ["meteor", "wurst", "cheat", "liquidbounce", "impact", "aristois", "future", "inertia", "sigma", "@remote"]
    verdict: cheat
    punish: true
    reason: "Client de triche"
  - name: "cheat-mods"
    mods: ["wurst", "meteor", "liquidbounce", "thunderhack", "aristois", "bleachhack", "coffee client", "lumina", "killaura", "xray", "chestesp", "trouser streak", "glazed", "ui utils", "@remote"]
    verdict: cheat
    punish: true
    reason: "Mod interdit"
  # Whitelist : seuls ces clients sont autorisés (désactivée par défaut)
  - name: "whitelist"
    enabled: false
    brand-not: ["vanilla", "fabric", "forge", "lunarclient"]
    verdict: cheat
    punish: true
    reason: "Client non autorisé"
  # Un client vanilla n'enregistre aucun canal : "vanilla" avec des canaux = faux brand
  - name: "fake-vanilla"
    brand: ["regex:^(vanilla|minecraft)$"]
    channels-any: ["*"]
    verdict: suspect
    score: 5
    reason: "Faux brand vanilla"
  # Brands envoyés en dur par des clients de triche pour imiter Lunar
  - name: "liquidbounce-spoof"
    brand: ["regex:^lunarclient:v2\\.21\\.33-2612$"]
    verdict: suspect
    score: 5
    reason: "Faux Lunar (LiquidBounce)"
  - name: "thunderhack-spoof"
    brand: ["regex:^lunarclient:1\\.20\\.(4|1)$"]
    verdict: suspect
    score: 5
    reason: "Faux Lunar (ThunderHack)"
  - name: "cheatbreaker-spoof"
    brand: ["regex:^CB$"]
    verdict: suspect
    score: 5
    reason: "Faux CheatBreaker"
  # Un brand Lunar/Feather sans ses canaux (désactivées : à tester avant, risque de faux positifs)
  - name: "fake-lunar"
    enabled: false
    brand: ["lunarclient"]
    channels-none: ["lunar*", "apollo*"]
    verdict: suspect
    reason: "Faux Lunar (aucun canal Lunar)"
  - name: "fake-feather"
    enabled: false
    brand: ["feather"]
    channels-none: ["feather*"]
    verdict: suspect
    reason: "Faux Feather (aucun canal Feather)"
  - name: "fake-geyser"
    brand: ["geyser"]
    bedrock: false
    verdict: suspect
    score: 5
    reason: "Faux joueur Geyser"
  - name: "blank-brand"
    brand: ["regex:^$"]
    verdict: suspect
    score: 3
    reason: "Brand vide"
  - name: "vanilla-variant"
    brand: ["vanilla"]
    brand-not: ["regex:^vanilla$"]
    verdict: suspect
    score: 3
    reason: "Variante bizarre de vanilla"
  # Mods faits pour cacher les autres mods
  - name: "hider-mods"
    mods: ["opsec", "exploitpreventer", "noexploit"]
    verdict: suspect
    score: 5
    reason: "Mod masqueur"
  # Client qui bloque la sonde par panneau (seulement si la sonde est activée)
  - name: "probe-protected"
    probe: protected
    verdict: protected
    score: 4
    alert: false
    reason: "Bloque la sonde par panneau"

blacklist:
  enabled: true
  # true : prévient seulement le staff, sans appliquer aucune sanction (pour tester ta config)
  observe-only: false
  # true : les joueurs qui ont la permission admin échappent aux règles, sanctions et sondes (pour tester des clients de triche)
  admins-bypass: false
  # Secondes affichées à l'écran du joueur avant un KICK ou un BAN (0 = immédiat)
  kick-delay-seconds: 5
  # Commande utilisée par l'action BAN
  ban:
    # auto (LiteBans > LibertyBans > AdvancedBan > vanilla), litebans, libertybans, advancedban, vanilla ou custom
    plugin: auto
    # Durée par défaut (ex : 7d, 12h). Vide = permanent. Le /ban vanilla ne gère pas la durée.
    # Une action peut avoir sa propre durée : "BAN:7d:raison"
    duration: ""
    # Utilisées seulement avec plugin: custom
    custom-command: "ban %player% %reason%"
    custom-temp-command: "tempban %player% %duration% %reason%"
  # Sanction automatique si un joueur se fait kick X fois en Y minutes (il se reconnecte en boucle)
  repeat-offender:
    enabled: true
    kicks: 3
    within-minutes: 10
    actions:
      - "NOTIFY"
      - "BAN:1d:Reconnexions répétées avec un client non autorisé"
  # Actions déclenchées si un client ou un mod est sanctionné (si les sanctions graduées sont désactivées).
  # Types disponibles : KICK, BAN, COMMAND, MESSAGE (message au joueur), NOTIFY
  # Variables : %player%, %brand%
  actions:
    - "NOTIFY" # Alerte les administrateurs en jeu
    - "KICK:<red>Les clients modifiés ne sont pas autorisés sur ce serveur !"
    # - "COMMAND:kick %player% Client interdit"
    # - "BAN:Triche (Client Interdit)"
  # Sanctions graduées : les infractions sont comptées (historique requis) et chaque étape a ses actions.
  # Au-delà de la dernière étape, c'est la dernière qui s'applique. Variable en plus : %strike%
  graduated:
    enabled: false
    window-days: 30 # Les infractions plus anciennes ne comptent plus
    steps:
      1:
        - "NOTIFY"
        - "MESSAGE:<red>Attention : ton client (%brand%) n'est pas autorisé. Prochaine fois : kick."
      2:
        - "NOTIFY"
        - "KICK:<red>Client non autorisé (infraction n°%strike%)"
      3:
        - "NOTIFY"
        - "BAN:Client non autorisé (infraction n°%strike%)"
```
