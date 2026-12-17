package santexfr.common;

import santexfr.common.rules.RuleEngine;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Services de fond communs à toutes les plateformes : signatures distantes, résumé Discord, tableau de bord web
 * et nettoyage des sessions. {@link #start()} après chaque chargement de la config, {@link #stop()} à l'arrêt.
 */
public final class CommonServices{
    private static final long SWEEP_MS=5*60_000L;

    private CommonServices(){}

    /** (Re)démarre les services selon les réglages actuels. */
    public static synchronized void start(){
        Tasks.cancelAll();
        final Settings st=Platform.get().settings();
        Signatures.start(st);
        DiscordSummary.start(st);
        Tasks.every("session-sweep",CommonServices::sweep,SWEEP_MS,SWEEP_MS);
        //Le serveur web ne doit pas retarder le chargement
        Tasks.once("dashboard",()->Dashboard.start(st),0);
    }

    /** Arrête tout (arrêt du serveur ou désactivation du plugin). */
    public static synchronized void stop(){
        DiscordSummary.stop();
        Dashboard.stop();
        Tasks.shutdown();
    }

    /** Oublie les joueurs partis sans que la plateforme ait vu leur déconnexion (ex : pendant la configuration). */
    static void sweep(){
        final Set<UUID> online=new HashSet<>();
        for(final Platform.PlayerInfo p:Platform.get().onlinePlayers())online.add(p.id());
        //Liste vide : serveur vide, ou plateforme qui n'a pas pu la lire ; dans le doute on ne retire rien
        if(online.isEmpty())return;
        VerdictStore.retain(online);
        RuleEngine.retain(online);
        Punisher.retain(online);
        Platform.get().sweep(online);
    }
}
