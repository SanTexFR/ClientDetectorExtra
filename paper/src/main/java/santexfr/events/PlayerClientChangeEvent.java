package santexfr.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Déclenché quand un joueur change de client, en jeu ou depuis sa dernière connexion. */
public class PlayerClientChangeEvent extends Event{
    private static final HandlerList HANDLERS=new HandlerList();
    private final Player player;
    private final String oldBrand;
    private final String newBrand;
    private final boolean inGame;

    public PlayerClientChangeEvent(@NotNull Player player,@NotNull String oldBrand,@NotNull String newBrand,boolean inGame){
        this.player=player;
        this.oldBrand=oldBrand;
        this.newBrand=newBrand;
        this.inGame=inGame;
    }

    @NotNull public Player getPlayer(){return player;}
    @NotNull public String getOldBrand(){return oldBrand;}
    @NotNull public String getNewBrand(){return newBrand;}
    /** true si le changement a eu lieu en pleine partie, false s'il date de la dernière connexion. */
    public boolean isInGame(){return inGame;}

    @Override @NotNull public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
