package santexfr;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import santexfr.api.ClientDetectorAPI;
import santexfr.events.PlayerClientChangeEvent;
import santexfr.events.PlayerClientDetectEvent;
import santexfr.internal.HistoryManager;
import santexfr.internal.Verdicts;
import santexfr.utils.BanHandler;
import santexfr.utils.WebhookNotifier;

import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

@SuppressWarnings({"unused","UnusedReturnValue"})
public class DetectorManager implements Listener{
    private static final @NotNull ConcurrentHashMap<@NotNull String,@NotNull Set<@NotNull Player>> clientCache = new ConcurrentHashMap<>();
    private static final @NotNull ConcurrentHashMap<UUID, String> playerToBrand = new ConcurrentHashMap<>();

    public static @NotNull ConcurrentHashMap<@NotNull String,@NotNull Set<@NotNull Player>> getClientCache(){
        return clientCache;
    }

    public static String getBrandOf(Player p) {
        return playerToBrand.get(p.getUniqueId());
    }

    public static void updateBrand(Player p, String newBrand) {
        UUID uuid = p.getUniqueId();
        String old = playerToBrand.get(uuid);

        if (old != null) {
            Set<Player> players = clientCache.get(old);
            if (players != null) players.remove(p);
        }

        playerToBrand.put(uuid, newBrand);
        clientCache.computeIfAbsent(newBrand, k -> ConcurrentHashMap.newKeySet()).add(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        final ClientDetectorExtra instance = ClientDetectorExtra.getInstance();
        final Player p = e.getPlayer();
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(() -> Updater.notify(p), 40L);

        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(() -> {
            if (!p.isOnline()) return;

            final String pName = p.getName();
            final ClientDetectorAPI api = ClientDetectorExtra.getApi();
            final String brand = api.getClientBrand(p);
            final boolean bedrock = api.isBedrock(p);
            instance.debug("Connexion de " + pName + " : brand=\"" + brand + "\", bedrock=" + bedrock);

            updateBrand(p, brand);

            ClientDetectorExtra.getServerImplementation().global().execute(() ->
                    Bukkit.getPluginManager().callEvent(new PlayerClientDetectEvent(p, brand, bedrock)));

            checkBrand(instance, p, brand);
            checkBrandShape(instance, p, brand, bedrock);
            for (Map.Entry<Pattern, String> spoof : instance.getSettings().spoofBrands.entrySet()) {
                if (spoof.getKey().matcher(brand.trim()).matches()) {
                    onSpoof(instance, p, brand + " (" + spoof.getValue() + ")");
                    break;
                }
            }

            ClientDetectorExtra.getServerImplementation().async().runNow(() -> {
                final String message = instance.getRawMessage("player-info")
                        .replace("%player%", pName)
                        .replace("%brand%", brand)
                        .replace("%is_bedrock%", instance.yesNo(bedrock));
                instance.broadcastAdmins(instance.getPrefix() + message);

                handleJoinWebhook(instance, p, brand, bedrock);

                final HistoryManager history = instance.getHistoryManager();
                if (history != null) {
                    final String base = api.getBaseBrand(brand);
                    if (history.isNewClient(base) && instance.getSettings().alertUnknownClient) {
                        instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-unknown-client")
                                .replace("%player%", pName).replace("%brand%", brand));
                        if (instance.getSettings().webhookAlertUnknown) WebhookNotifier.notify("unknown", p, Map.of("client", brand));
                    }
                    final String previous = history.record(p.getUniqueId(), pName, brand, bedrock);
                    if (previous != null && !previous.equals(brand)) {
                        onClientChange(instance, p, previous, brand, false);
                    }
                }
            });
        }, 3L);
    }

    /**
     * Appelé à chaque changement de client : lance l'événement, et si activé, alerte le staff et Discord.
     * @param inGame true si le changement a lieu en pleine partie, false s'il date de la dernière connexion
     */
    public static void onClientChange(ClientDetectorExtra instance, Player p, String oldBrand, String newBrand, boolean inGame) {
        ClientDetectorExtra.getServerImplementation().global().execute(() ->
                Bukkit.getPluginManager().callEvent(new PlayerClientChangeEvent(p, oldBrand, newBrand, inGame)));

        if (!inGame && !instance.getSettings().historyAlertOnChange) return;

        final String name = p.getName();
        instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage(inGame ? "alert-ingame-change" : "alert-login-change")
                .replace("%player%", name).replace("%old%", oldBrand).replace("%new%", newBrand));

        if (instance.isWebhookAlertChange()) WebhookNotifier.notify("change", p, Map.of("old", oldBrand, "new", newBrand));
    }

    private static boolean matchesAny(@NotNull String value, @NotNull List<String> keywords) {
        final String lower = value.toLowerCase();
        for (String keyword : keywords) {
            if (!keyword.isEmpty() && lower.contains(keyword.toLowerCase())) return true;
        }
        return false;
    }

    /** Blacklist/whitelist des clients. */
    private void checkBrand(ClientDetectorExtra instance, Player p, String brand) {
        final Settings st = instance.getSettings();
        if (!st.blacklistEnabled) return;
        if (p.hasPermission("clientdetector.bypass.blacklist")) return;

        if (isBrandRestricted(st, brand)) punish(instance, p, brand, st.whitelistMode ? "alert-whitelist" : "alert-blacklist");
    }

    /** Blacklist des mods, appelée par ModChannelListener une fois les mods détectés. */
    public static void checkMods(ClientDetectorExtra instance, Player p, List<String> mods) {
        final Settings st = instance.getSettings();

        // Mods "masqueurs" : leur seul but est de cacher les autres mods (OpSec, ExploitPreventer...)
        final List<String> hiders = new ArrayList<>();
        for (String mod : mods) {
            if (matchesAny(mod, st.hiderMods)) hiders.add(mod);
        }
        if (!hiders.isEmpty()) {
            Verdicts.flag(p, Verdicts.Level.SUSPECT, "hider: " + String.join(", ", hiders));
            instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-hider")
                    .replace("%player%", p.getName()).replace("%mods%", String.join(", ", hiders)));
        }

        if (!st.blacklistEnabled) return;
        if (p.hasPermission("clientdetector.bypass.blacklist")) return;

        final List<String> found = forbiddenMods(st, mods);
        if (!found.isEmpty()) punish(instance, p, String.join(", ", found), "alert-blacklist-mod");
    }

    /** Faux joueur Bedrock et brand vide ou bizarre (règles reprises d'AntiSpoof). */
    private static void checkBrandShape(ClientDetectorExtra instance, Player p, String brand, boolean bedrock) {
        final Settings st = instance.getSettings();
        final String lower = brand.trim().toLowerCase();
        if (st.geyserCheck && lower.contains("geyser") && !bedrock) {
            onSpoof(instance, p, brand + " (Geyser non confirmé par Floodgate)");
            return;
        }
        if (st.blankBrandCheck) {
            if (lower.isEmpty()) {
                onSpoof(instance, p, "(brand vide)");
            } else if (lower.contains("vanilla") && !lower.equals("vanilla")) {
                onSpoof(instance, p, brand + " (variante de vanilla)");
            }
        }
    }

    /** Faux brand détecté (ex : "vanilla" avec des canaux de mods) : alerte, et sanction si activée. */
    public static void onSpoof(ClientDetectorExtra instance, Player p, String detail) {
        if (p.hasPermission("clientdetector.bypass.blacklist")) return;
        Verdicts.flag(p, Verdicts.Level.SUSPECT, detail);
        if (instance.getSettings().blacklistEnabled && instance.getSettings().punishSpoof) {
            punish(instance, p, detail, "alert-spoof");
        } else {
            instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-spoof")
                    .replace("%player%", p.getName()).replace("%brand%", detail));
        }
    }

    /** Gère le mode observation et les sanctions graduées, puis exécute les actions. */
    private static void punish(ClientDetectorExtra instance, Player p, String detail, String alertKey) {
        final Settings st = instance.getSettings();
        Verdicts.flag(p, Verdicts.Level.CHEAT, detail);

        if (st.observeOnly) {
            instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-observe")
                    + instance.getRawMessage(alertKey).replace("%player%", p.getName()).replace("%brand%", detail));
            return;
        }

        final HistoryManager history = instance.getHistoryManager();
        if (!st.graduatedEnabled || history == null) {
            executeActions(instance, p, detail, alertKey, st.actions, 0);
            return;
        }

        ClientDetectorExtra.getServerImplementation().async().runNow(() -> {
            final long since = System.currentTimeMillis() - st.graduatedWindowDays * 86_400_000L;
            final int strike = history.addViolation(p.getUniqueId(), detail, since);
            executeActions(instance, p, detail, alertKey, st.actionsForStrike(strike), strike);
        });
    }

    /** Kicks récents (horodatages) par joueur, pour détecter les reconnexions en boucle. */
    private static final Map<UUID, Deque<Long>> recentKicks = new ConcurrentHashMap<>();

    /** Enregistre un kick et renvoie le nombre de kicks dans la fenêtre configurée. */
    private static int recordKick(UUID uuid, int windowMinutes) {
        final long now = System.currentTimeMillis();
        final long since = now - windowMinutes * 60_000L;
        final Deque<Long> kicks = recentKicks.computeIfAbsent(uuid, k -> new ConcurrentLinkedDeque<>());
        kicks.addLast(now);
        while (!kicks.isEmpty() && kicks.peekFirst() < since) kicks.pollFirst();
        return kicks.size();
    }

    private static void executeActions(ClientDetectorExtra instance, Player p, String detail, String alertKey, List<String> actions, int strike) {
        final Settings st = instance.getSettings();

        // Reconnexions en boucle : après X kicks en Y minutes, on applique les actions "repeat-offender"
        if (st.repeatEnabled && actions.stream().anyMatch(a -> a.trim().toUpperCase().startsWith("KICK"))) {
            final int kicks = recordKick(p.getUniqueId(), st.repeatWithinMinutes);
            instance.debug(p.getName() + " : kick n°" + kicks + " en " + st.repeatWithinMinutes + " min (seuil " + st.repeatKicks + ")");
            if (kicks >= st.repeatKicks && !st.repeatActions.isEmpty()) {
                recentKicks.remove(p.getUniqueId());
                instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-repeat")
                        .replace("%player%", p.getName()).replace("%kicks%", String.valueOf(kicks))
                        .replace("%minutes%", String.valueOf(st.repeatWithinMinutes)));
                actions = st.repeatActions;
            }
        }
        instance.debug("Actions pour " + p.getName() + " (" + detail + ", infraction " + strike + ") : " + actions);

        final int delay = st.kickDelaySeconds;
        boolean graceShown = false;

        for (String action : actions) {
            String[] parts = action.split(":", 2);
            String type = parts[0].trim().toUpperCase();
            String value = parts.length > 1 ? parts[1].replace("%player%", p.getName()).replace("%brand%", detail).replace("%strike%", String.valueOf(strike)) : "";

            // Délai de grâce : titre à l'écran, puis la sanction quelques secondes plus tard
            if (delay > 0 && (type.equals("KICK") || type.equals("BAN")) && !graceShown) {
                graceShown = true;
                showGraceTitle(instance, p, delay);
            }
            final long delayTicks = (type.equals("KICK") || type.equals("BAN")) ? delay * 20L : 0L;

            switch (type) {
                case "KICK" -> runLater(p, delayTicks, () -> p.kick(value.isEmpty()
                        ? LegacyComponentSerializer.legacySection().deserialize(instance.getRawMessage("blacklist-default-kick"))
                        : MiniMessage.miniMessage().deserialize(value)));
                case "BAN" -> runLater(p, delayTicks, () -> BanHandler.ban(p, value));
                case "COMMAND" -> ClientDetectorExtra.getServerImplementation().global().run(() ->
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), value));
                case "MESSAGE" -> ClientDetectorExtra.getServerImplementation().entity(p).run(() ->
                        p.sendMessage(MiniMessage.miniMessage().deserialize(value)));
                case "NOTIFY" -> {
                    String alert = instance.getRawMessage(alertKey).replace("%player%", p.getName()).replace("%brand%", detail);
                    if (strike > 0) alert += instance.getRawMessage("alert-strike").replace("%strike%", String.valueOf(strike));
                    instance.broadcastAdmins(instance.getPrefix() + alert);
                    if (instance.getSettings().webhookAlertBlacklist)
                        WebhookNotifier.notify("blacklist", p, Map.of("reason", detail, "strike", String.valueOf(strike)));
                }
                default -> instance.getLogger().warning("Action inconnue dans la blacklist : " + action);
            }
        }
    }

    private static void runLater(Player p, long ticks, Runnable task) {
        if (ticks <= 0) ClientDetectorExtra.getServerImplementation().entity(p).run(() -> { if (p.isOnline()) task.run(); });
        else ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(() -> { if (p.isOnline()) task.run(); }, ticks);
    }

    private static void showGraceTitle(ClientDetectorExtra instance, Player p, int seconds) {
        final var legacy = LegacyComponentSerializer.legacySection();
        final Title title = Title.title(
                legacy.deserialize(instance.getRawMessage("grace-title")),
                legacy.deserialize(instance.getRawMessage("grace-subtitle").replace("%seconds%", String.valueOf(seconds))),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(seconds), Duration.ofMillis(250)));
        ClientDetectorExtra.getServerImplementation().entity(p).run(() -> p.showTitle(title));
    }

    private void handleJoinWebhook(ClientDetectorExtra instance, Player p, String brand, boolean bedrock) {
        if (!instance.isWebhookEnabled()) return;

        final boolean shouldSend = (instance.isWebhookAlertBedrock() && bedrock)
                || instance.isWebhookAllClients()
                || matchesAny(brand, instance.getWebhookAlertBrands());
        if (!shouldSend) return;

        // Envoyé ~3 s après la connexion, une fois les mods du joueur connus
        ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(() -> {
            if (p.isOnline()) WebhookNotifier.notify("join", p, Map.of("client", brand));
        }, 60L);
    }

    /** Vrai si la blacklist/whitelist des clients sanctionne ce brand (sans tenir compte du bypass). */
    public static boolean isBrandRestricted(@NotNull Settings st, @NotNull String brand) {
        return st.whitelistMode ? !matchesAny(brand, st.allowedBrands) : matchesAny(brand, st.restrictedBrands);
    }

    /** Mods de la liste qui sont interdits. */
    public static @NotNull List<String> forbiddenMods(@NotNull Settings st, @NotNull List<String> mods) {
        final List<String> found = new ArrayList<>();
        for (String mod : mods) {
            if (matchesAny(mod, st.restrictedMods)) found.add(mod);
        }
        return found;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        final Player p = e.getPlayer();
        final UUID uuid = p.getUniqueId();
        Verdicts.clear(uuid);
        String brand = playerToBrand.remove(uuid);

        if (brand == null) return;

        Set<Player> players = clientCache.get(brand);
        if (players == null) return;

        players.remove(p);
        if (players.isEmpty()) {
            clientCache.remove(brand);
        }
    }
}
