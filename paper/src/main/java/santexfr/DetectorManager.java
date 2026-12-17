package santexfr;

import santexfr.common.Detections;
import santexfr.common.Signatures;
import santexfr.common.VerdictStore;
import santexfr.common.Sanitize;
import santexfr.common.Settings;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;
import santexfr.internal.ModChannelListener;
import santexfr.internal.SignProbe;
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
import santexfr.common.HistoryManager;
import santexfr.internal.Verdicts;
import santexfr.utils.BanHandler;
import santexfr.utils.WebhookNotifier;

import java.time.Duration;
import java.util.*;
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

            // Sur la région du joueur (Folia) : les listeners peuvent agir sur lui
            ClientDetectorExtra.getServerImplementation().entity(p).run(() ->
                    Bukkit.getPluginManager().callEvent(new PlayerClientDetectEvent(p, brand, bedrock)));

            // Brand pas encore reçu : les règles seront évaluées à son arrivée (BrandMessageListener)
            if (!brand.equals("Unknown")) evaluateRules(instance, p, RuleEngine.Phase.JOIN);
            // Canaux connus quelques secondes après la connexion (même si le client n'en enregistre aucun)
            ClientDetectorExtra.getServerImplementation().entity(p).runDelayed(() -> {
                if (!p.isOnline()) return;
                ModChannelListener.syncListeningChannels(p);
                ModChannelListener.analyze(p);
                final List<RuleEngine.Match> found = evaluateRules(instance, p, RuleEngine.Phase.MODS);
                maybeProbe(instance, p, found);
            }, 80L);

            ClientDetectorExtra.getServerImplementation().async().runNow(() -> {
                final String message = instance.getRawMessage("player-info")
                        .replace("%player%", pName)
                        .replace("%brand%", brand)
                        .replace("%is_bedrock%", instance.yesNo(bedrock));
                instance.broadcastAdmins(instance.getPrefix() + message, false);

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
        ClientDetectorExtra.getServerImplementation().entity(p).run(() ->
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

    //RÈGLES

    /** Résultat de la sonde par panneau de chaque joueur, pour les règles "probe:". */
    private static final Map<UUID, Rule.Probe> probeResults = new ConcurrentHashMap<>();

    /** Appelé par la sonde par panneau quand elle a un résultat : enregistre-le et réévalue les règles. */
    public static void onProbeResult(ClientDetectorExtra instance, Player p, Rule.Probe result) {
        probeResults.put(p.getUniqueId(), result);
        evaluateRules(instance, p, RuleEngine.Phase.PROBE);
    }

    /** Ce qu'on sait du joueur pour les règles. */
    public static @NotNull RuleContext context(Player p) {
        final String brand = getBrandOf(p);
        return new RuleContext(brand != null ? brand : ClientDetectorExtra.getApi().getClientBrand(p),
                ClientDetectorExtra.getApi().isBedrock(p), ModChannelListener.getNamespaces(p),
                ModChannelListener.getMods(p), probeResults.get(p.getUniqueId()));
    }

    /**
     * Évalue les règles disponibles à cette étape et applique leurs conséquences (code commun).
     * @return les règles qui viennent de se déclencher
     */
    public static List<RuleEngine.Match> evaluateRules(ClientDetectorExtra instance, Player p, RuleEngine.Phase phase) {
        if (instance.bypasses(p, "clientdetector.bypass.blacklist")) return List.of();
        final Settings st = instance.getSettings();
        final List<RuleEngine.Match> matches = RuleEngine.evaluate(p.getUniqueId(), st.rules, context(p), phase);
        Detections.apply(p.getUniqueId(), p.getName(), matches, new Detections.Sink() {
            @Override
            public void flag(@NotNull VerdictStore.Level level, @NotNull String reason) {
                Verdicts.flag(p, level, reason);
            }

            @Override
            public void punish(@NotNull String detail, @NotNull String template) {
                DetectorManager.punish(instance, p, detail, template);
            }

            @Override
            public void alert(@NotNull String template, @NotNull String detail) {
                instance.broadcastAdmins(instance.getPrefix() + template.replace("%player%", p.getName()).replace("%brand%", detail));
            }

            @Override
            public @NotNull String raw(@NotNull String key) {
                return instance.getRawMessage(key);
            }
        });
        return matches;
    }

    /**
     * Sonde automatique quand les canaux rendent le joueur douteux : brand vanilla avec des canaux,
     * ou règle de canaux qui le rend suspect. Sans effet si la sonde tourne déjà à chaque connexion.
     */
    private static void maybeProbe(ClientDetectorExtra instance, Player p, List<RuleEngine.Match> found) {
        final Settings st = instance.getSettings();
        final SignProbe probe = SignProbe.get();
        if (!st.probeOnSuspiciousChannels || st.signProbeEnabled || probe == null || Signatures.probeKeys(st).isEmpty()) return;
        if (instance.bypasses(p, "clientdetector.bypass.probe") || probe.isRunning(p.getUniqueId())) return;
        if (!RuleEngine.suspiciousChannels(context(p), found)) return;
        instance.debug("Sonde automatique pour " + p.getName() + " (canaux suspects)");
        probe.start(p, null, false);
    }

    /** Oublie les joueurs partis sans PlayerQuitEvent. */
    public static void sweep(Set<UUID> online) {
        playerToBrand.keySet().retainAll(online);
        probeResults.keySet().retainAll(online);
        punishedThisSession.retainAll(online);
        recentKicks.keySet().retainAll(online);
        for (Set<Player> players : clientCache.values()) players.removeIf(pl -> !online.contains(pl.getUniqueId()));
        clientCache.values().removeIf(Set::isEmpty);
    }

    /** Joueurs déjà sanctionnés pendant cette session : une 2e règle ne compte pas un 2e kick ou une 2e infraction. */
    private static final Set<UUID> punishedThisSession = ConcurrentHashMap.newKeySet();

    private static void punish(ClientDetectorExtra instance, Player p, String detail, String alertTemplate) {
        final Settings st = instance.getSettings();
        if (!st.observeOnly && !punishedThisSession.add(p.getUniqueId())) {
            instance.broadcastAdmins(instance.getPrefix() + alertTemplate.replace("%player%", p.getName()).replace("%brand%", detail));
            return;
        }

        if (st.observeOnly) {
            instance.broadcastAdmins(instance.getPrefix() + instance.getRawMessage("alert-observe")
                    + alertTemplate.replace("%player%", p.getName()).replace("%brand%", detail));
            return;
        }

        final HistoryManager history = instance.getHistoryManager();
        if (!st.graduatedEnabled || history == null) {
            executeActions(instance, p, detail, alertTemplate, st.actions, 0);
            return;
        }

        ClientDetectorExtra.getServerImplementation().async().runNow(() -> {
            final long since = System.currentTimeMillis() - st.graduatedWindowDays * 86_400_000L;
            final int strike = history.addViolation(p.getUniqueId(), detail, since);
            executeActions(instance, p, detail, alertTemplate, st.actionsForStrike(strike), strike);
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

    private static void executeActions(ClientDetectorExtra instance, Player p, String detail, String alertTemplate, List<String> actions, int strike) {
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
            // Valeurs du client nettoyées : pas d'arguments ajoutés aux commandes console, pas de balises dans les messages
            final String safeDetail = type.equals("COMMAND") || type.equals("BAN") ? Sanitize.forCommand(detail)
                    : type.equals("KICK") || type.equals("MESSAGE") ? Sanitize.forMiniMessage(detail) : detail;
            String value = parts.length > 1 ? parts[1].replace("%player%", p.getName()).replace("%brand%", safeDetail).replace("%strike%", String.valueOf(strike)) : "";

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
                // Le ban s'applique même si le joueur s'est déconnecté pendant le délai de grâce
                case "BAN" -> {
                    if (delayTicks <= 0) BanHandler.ban(p, value);
                    else ClientDetectorExtra.getServerImplementation().global().runDelayed(() -> BanHandler.ban(p, value), delayTicks);
                }
                case "COMMAND" -> ClientDetectorExtra.getServerImplementation().global().run(() ->
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), value));
                case "MESSAGE" -> ClientDetectorExtra.getServerImplementation().entity(p).run(() ->
                        p.sendMessage(MiniMessage.miniMessage().deserialize(value)));
                case "NOTIFY" -> {
                    String alert = alertTemplate.replace("%player%", p.getName()).replace("%brand%", detail);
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

    @EventHandler
    public void onQuit(PlayerQuitEvent e){
        final Player p = e.getPlayer();
        final UUID uuid = p.getUniqueId();
        VerdictStore.clear(uuid);
        punishedThisSession.remove(uuid);
        RuleEngine.clear(uuid);
        probeResults.remove(uuid);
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
