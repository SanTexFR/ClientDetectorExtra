package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sanctions communes (Velocity, Fabric) : mode observation, sanctions graduées (historique requis),
 * récidive, délai de grâce, puis exécution des actions KICK, BAN, COMMAND, MESSAGE, NOTIFY.
 */
public final class Punisher{
    /** Le joueur sanctionné, vu par le code commun. */
    public interface Target{
        @NotNull UUID id();
        @NotNull String name();
        boolean online();
        /** Expulse le joueur ; message MiniMessage, ou null pour le message par défaut. */
        void kick(@Nullable String rawMessage);
        /** Bannit (valeur de l'action : "raison" ou "7d:raison"). */
        void ban(@NotNull String value);
        void message(@NotNull String rawMessage);
        /** Titre "déconnexion dans X secondes". */
        void showGrace(int seconds);
    }

    /** Ce que la plateforme fournit pour appliquer les actions. */
    public interface Host{
        /** Alerte le staff : modèle MiniMessage + placeholders (échappés par la plateforme). */
        void notifyStaff(@NotNull String rawTemplate,@NotNull String... placeholders);
        void runCommand(@NotNull String command);
        void later(@NotNull Runnable task,long delayMillis);
        void webhookBlacklist(@NotNull Target target,@NotNull String detail,int strike);
        @NotNull String raw(@NotNull String key);
        @Nullable HistoryManager history();
    }

    /** Joueurs déjà sanctionnés pendant cette session : une 2e règle ne doit pas compter un 2e kick ou une 2e infraction. */
    private static final Set<UUID> punished=ConcurrentHashMap.newKeySet();

    private Punisher(){}

    /** À appeler à la déconnexion du joueur. */
    public static void clear(@NotNull UUID player){
        punished.remove(player);
    }

    public static void retain(@NotNull Set<UUID> online){
        punished.retainAll(online);
    }

    /**
     * @param alertTemplate message d'alerte MiniMessage avec %player% et %brand% (le détail)
     */
    public static void punish(@NotNull Host host,@NotNull Target target,@NotNull String detail,@NotNull String alertTemplate){
        final Settings st=Platform.get().settings();
        if(!st.observeOnly&&!punished.add(target.id())){
            //Déjà sanctionné pendant cette session : simple alerte
            host.notifyStaff(host.raw("prefix")+alertTemplate,"%player%",target.name(),"%brand%",detail);
            return;
        }
        if(st.observeOnly){
            host.notifyStaff(host.raw("prefix")+host.raw("alert-observe")+alertTemplate,"%player%",target.name(),"%brand%",detail);
            return;
        }
        final HistoryManager history=host.history();
        if(!st.graduatedEnabled||history==null){
            execute(host,target,detail,alertTemplate,st.actions,0);
            return;
        }
        Platform.get().runAsync(()->{
            final long since=System.currentTimeMillis()-st.graduatedWindowDays*86_400_000L;
            final int strike=history.addViolation(target.id(),detail,since);
            execute(host,target,detail,alertTemplate,st.actionsForStrike(strike),strike);
        });
    }

    private static void execute(@NotNull Host host,@NotNull Target target,@NotNull String detail,@NotNull String alertTemplate,
                                @NotNull List<String> actions,int strike){
        final Settings st=Platform.get().settings();
        if(st.repeatEnabled&&Actions.containsKick(actions)){
            final int kicks=Actions.recordKick(target.id(),st.repeatWithinMinutes);
            Platform.get().debug(target.name()+" : kick n°"+kicks+" en "+st.repeatWithinMinutes+" min (seuil "+st.repeatKicks+")");
            if(kicks>=st.repeatKicks&&!st.repeatActions.isEmpty()){
                Actions.resetKicks(target.id());
                host.notifyStaff(host.raw("prefix")+host.raw("alert-repeat"),"%player%",target.name(),
                        "%kicks%",String.valueOf(kicks),"%minutes%",String.valueOf(st.repeatWithinMinutes));
                actions=st.repeatActions;
            }
        }
        Platform.get().debug("Actions pour "+target.name()+" ("+detail+", infraction "+strike+") : "+actions);

        final long delayMs=st.kickDelaySeconds*1000L;
        boolean graceShown=false;
        for(final String action:actions){
            final String[] parts=action.split(":",2);
            final String type=parts[0].trim().toUpperCase(Locale.ROOT);
            //Valeurs du client nettoyées dans les commandes console (BAN, COMMAND)
            //et échappées dans les messages MiniMessage (KICK, MESSAGE)
            final String safeDetail=type.equals("COMMAND")||type.equals("BAN")?Sanitize.forCommand(detail)
                    :type.equals("KICK")||type.equals("MESSAGE")?Sanitize.forMiniMessage(detail):detail;
            final String value=parts.length>1?parts[1].replace("%player%",target.name()).replace("%brand%",safeDetail).replace("%strike%",String.valueOf(strike)):"";
            final boolean disconnects=type.equals("KICK")||type.equals("BAN");
            if(disconnects&&delayMs>0&&!graceShown){
                graceShown=true;
                target.showGrace(st.kickDelaySeconds);
            }
            final long delay=disconnects?delayMs:0;
            switch(type){
                case "KICK"->host.later(()->{
                    if(target.online())target.kick(value.isEmpty()?null:value);
                },delay);
                case "BAN"->host.later(()->target.ban(value),delay);
                case "COMMAND"->host.runCommand(value);
                case "MESSAGE"->target.message(value);
                case "NOTIFY"->{
                    String alert=host.raw("prefix")+alertTemplate;
                    if(strike>0)alert+=host.raw("alert-strike").replace("%strike%",String.valueOf(strike));
                    host.notifyStaff(alert,"%player%",target.name(),"%brand%",detail);
                    if(st.webhookAlertBlacklist)host.webhookBlacklist(target,detail,strike);
                }
                default->Platform.get().logger().warning("Action inconnue : "+action);
            }
        }
    }
}
