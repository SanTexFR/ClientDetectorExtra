package santexfr.api;

import org.jetbrains.annotations.NotNull;

/** Une connexion enregistrée dans l'historique : client, Bedrock et date (millisecondes). */
public record HistoryEntry(@NotNull String brand,boolean bedrock,long time){}
