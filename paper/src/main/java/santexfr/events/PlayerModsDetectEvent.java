package santexfr.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Déclenché quelques secondes après la connexion, une fois les mods du joueur détectés. */
public class PlayerModsDetectEvent extends Event{
    private static final HandlerList HANDLERS=new HandlerList();
    private final Player player;
    private final List<String> mods;

    public PlayerModsDetectEvent(@NotNull Player player,@NotNull List<String> mods){
        this.player=player;
        this.mods=List.copyOf(mods);
    }

    @NotNull public Player getPlayer(){return player;}
    @NotNull public List<String> getMods(){return mods;}

    @Override @NotNull public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
