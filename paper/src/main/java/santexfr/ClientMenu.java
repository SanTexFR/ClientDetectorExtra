package santexfr;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.api.ClientDetectorAPI;
import santexfr.api.HistoryEntry;
import santexfr.internal.ModChannelListener;
import santexfr.internal.Verdicts;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Menus du plugin. Chaque inventaire porte un {@link Menu} comme holder : les clics sont reconnus par le holder
 * et par le numéro de slot, jamais par le titre ou le nom des items.
 */
@SuppressWarnings({"unused","UnusedReturnValue"})
public class ClientMenu implements Listener{
    private static final int ITEMS_PER_PAGE=45;
    private static final int SLOT_PREVIOUS=45,SLOT_BACK=49,SLOT_NEXT=53;
    private static final int SLOT_TP=10,SLOT_KICK=11,SLOT_UUID=12,SLOT_MODS=14,SLOT_HISTORY=15,SLOT_ACTION_BACK=16;

    private enum Type{MAIN,PLAYERS,ACTIONS,MODS,HISTORY}

    /** Holder qui identifie un menu et transporte son contexte. */
    private static final class Menu implements InventoryHolder{
        final Type type;
        final int page;
        final String brand;
        final UUID target;
        /** slot -> valeur (client ou joueur) pour les items de contenu. */
        final Map<Integer,String> slots=new HashMap<>();
        Inventory inventory;

        Menu(Type type,int page,@Nullable String brand,@Nullable UUID target){
            this.type=type;
            this.page=page;
            this.brand=brand;
            this.target=target;
        }

        @Override
        public @NotNull Inventory getInventory(){
            return inventory;
        }
    }

    private static @NotNull Component text(@NotNull String legacy){
        return LegacyComponentSerializer.legacySection().deserialize(legacy).decoration(TextDecoration.ITALIC,false);
    }

    private static @NotNull String msg(@NotNull String key){
        return ClientDetectorExtra.getInstance().getRawMessage(key);
    }

    private static @NotNull ItemStack item(@NotNull Material mat,@NotNull String name,@NotNull List<String> lore){
        final ItemStack item=new ItemStack(mat);
        final ItemMeta meta=item.getItemMeta();
        if(meta!=null){
            meta.displayName(text(name));
            if(!lore.isEmpty())meta.lore(lore.stream().map(ClientMenu::text).toList());
            item.setItemMeta(meta);
        }
        return item;
    }

    private static @NotNull ItemStack item(@NotNull Material mat,@NotNull String name){
        return item(mat,name,List.of());
    }

    private static @NotNull Inventory create(@NotNull Menu menu,int size,@NotNull String title){
        final Inventory inv=Bukkit.createInventory(menu,size,text(title));
        menu.inventory=inv;
        return inv;
    }

    private static void addNavigation(@NotNull Inventory inv,int page,int totalItems,boolean back){
        if(page>0)inv.setItem(SLOT_PREVIOUS,item(Material.ARROW,msg("gui-previous-page")));
        if(back)inv.setItem(SLOT_BACK,item(Material.BARRIER,msg("gui-back-button")));
        if((page+1)*ITEMS_PER_PAGE<totalItems)inv.setItem(SLOT_NEXT,item(Material.ARROW,msg("gui-next-page")));
    }

    public static void openMainMenu(@NotNull Player player,int page){
        final ClientDetectorAPI api=ClientDetectorExtra.getApi();
        final List<String> brands=new ArrayList<>(api.getActiveClientBrands());
        Collections.sort(brands);
        page=Math.max(0,page);

        final Menu menu=new Menu(Type.MAIN,page,null,null);
        final Inventory inv=create(menu,54,msg("gui-main-title").replace("%page%",String.valueOf(page+1)));

        final int start=page*ITEMS_PER_PAGE;
        final int end=Math.min(start+ITEMS_PER_PAGE,brands.size());
        for(int i=start;i<end;i++){
            final String brand=brands.get(i);
            final String count=String.valueOf(api.getPlayersByClientBrand(brand).size());
            final List<String> lore=ClientDetectorExtra.getInstance().getMessageList("gui-client-lore").stream()
                    .map(line->line.replace("%count%",count)).toList();
            inv.setItem(i-start,item(Material.BOOK,"§b"+brand,lore));
            menu.slots.put(i-start,brand);
        }

        addNavigation(inv,page,brands.size(),false);
        player.openInventory(inv);
    }

    public static void openPlayerListMenu(@NotNull Player player,@NotNull String brand,int page){
        final ClientDetectorAPI api=ClientDetectorExtra.getApi();
        final List<Player> players=api.getPlayersByClientBrand(brand);
        page=Math.max(0,page);

        final Menu menu=new Menu(Type.PLAYERS,page,brand,null);
        final Inventory inv=create(menu,54,msg("gui-sub-title").replace("%brand%",brand).replace("%page%",String.valueOf(page+1)));

        final int start=page*ITEMS_PER_PAGE;
        final int end=Math.min(start+ITEMS_PER_PAGE,players.size());
        for(int i=start;i<end;i++){
            final Player target=players.get(i);
            final List<String> lore=ClientDetectorExtra.getInstance().getMessageList("gui-player-lore").stream()
                    .map(line->line.replace("%uuid%",target.getUniqueId().toString())
                            .replace("%is_bedrock%",ClientDetectorExtra.getInstance().yesNo(api.isBedrock(target)))
                            .replace("%verdict%",Verdicts.display(target)))
                    .toList();
            final ItemStack head=item(Material.PLAYER_HEAD,"§e"+target.getName(),lore);
            if(head.getItemMeta() instanceof SkullMeta meta){
                meta.setOwningPlayer(target);
                head.setItemMeta(meta);
            }
            inv.setItem(i-start,head);
            menu.slots.put(i-start,target.getUniqueId().toString());
        }

        addNavigation(inv,page,players.size(),true);
        player.openInventory(inv);
    }

    public static void openActionMenu(@NotNull Player admin,@NotNull Player target){
        final Menu menu=new Menu(Type.ACTIONS,0,null,target.getUniqueId());
        final Inventory inv=create(menu,27,msg("gui-action-title").replace("%player%",target.getName()));

        inv.setItem(SLOT_TP,item(Material.ENDER_PEARL,msg("gui-action-teleport")));
        inv.setItem(SLOT_KICK,item(Material.IRON_DOOR,msg("gui-action-kick")));
        inv.setItem(SLOT_UUID,item(Material.NAME_TAG,msg("gui-action-uuid")));
        inv.setItem(SLOT_MODS,item(Material.COMMAND_BLOCK,msg("gui-action-mods")));
        inv.setItem(SLOT_HISTORY,item(Material.CLOCK,msg("gui-action-history")));
        inv.setItem(SLOT_ACTION_BACK,item(Material.BARRIER,msg("gui-back-button")));

        admin.openInventory(inv);
    }

    public static void openModsMenu(@NotNull Player admin,@NotNull Player target){
        final Menu menu=new Menu(Type.MODS,0,null,target.getUniqueId());
        final Inventory inv=create(menu,54,msg("gui-mods-title").replace("%player%",target.getName()));
        final List<String> mods=ModChannelListener.getModsDisplay(target);
        if(mods.isEmpty()){
            inv.setItem(22,item(Material.GRAY_DYE,msg("mods-empty").replace("%player%",target.getName())));
        }else{
            for(int i=0;i<Math.min(ITEMS_PER_PAGE,mods.size());i++)inv.setItem(i,item(Material.PAPER,"§f"+mods.get(i)));
        }
        inv.setItem(SLOT_BACK,item(Material.BARRIER,msg("gui-back-button")));
        admin.openInventory(inv);
    }

    public static void openHistoryMenu(@NotNull Player admin,@NotNull Player target){
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();
        final String targetName=target.getName();
        final UUID targetId=target.getUniqueId();
        ClientDetectorExtra.getApi().getHistory(targetName,ITEMS_PER_PAGE).thenAccept(entries->
                ClientDetectorExtra.getServerImplementation().entity(admin).run(()->{
                    if(!admin.isOnline())return;
                    final Menu menu=new Menu(Type.HISTORY,0,null,targetId);
                    final Inventory inv=create(menu,54,msg("gui-history-title").replace("%player%",targetName));
                    final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
                    if(entries.isEmpty()){
                        inv.setItem(22,item(Material.GRAY_DYE,msg(ClientDetectorExtra.getApi().isHistoryEnabled()?"history-empty":"history-disabled")));
                    }else{
                        for(int i=0;i<entries.size();i++){
                            final HistoryEntry en=entries.get(i);
                            inv.setItem(i,item(Material.MAP,"§b"+en.brand(),List.of(
                                    "§7"+fmt.format(new Date(en.time())),
                                    "§7Bedrock: §f"+inst.yesNo(en.bedrock()))));
                        }
                    }
                    inv.setItem(SLOT_BACK,item(Material.BARRIER,msg("gui-back-button")));
                    admin.openInventory(inv);
                }));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e){
        if(e.getInventory().getHolder() instanceof Menu)e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e){
        if(!(e.getInventory().getHolder() instanceof Menu menu))return;
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player player))return;
        //Clic dans l'inventaire du joueur (en bas) : ignoré
        if(e.getClickedInventory()==null||e.getClickedInventory()!=e.getInventory())return;

        final int slot=e.getRawSlot();
        final ClientDetectorExtra inst=ClientDetectorExtra.getInstance();

        switch(menu.type){
            case MAIN->{
                if(slot==SLOT_PREVIOUS)openMainMenu(player,menu.page-1);
                else if(slot==SLOT_NEXT)openMainMenu(player,menu.page+1);
                else if(menu.slots.containsKey(slot))openPlayerListMenu(player,menu.slots.get(slot),0);
            }
            case PLAYERS->{
                if(slot==SLOT_PREVIOUS)openPlayerListMenu(player,menu.brand,menu.page-1);
                else if(slot==SLOT_NEXT)openPlayerListMenu(player,menu.brand,menu.page+1);
                else if(slot==SLOT_BACK)openMainMenu(player,0);
                else if(menu.slots.containsKey(slot)){
                    final Player target=Bukkit.getPlayer(UUID.fromString(menu.slots.get(slot)));
                    if(target!=null)openActionMenu(player,target);
                    else player.sendMessage(inst.getMessage("target-offline"));
                }
            }
            case ACTIONS->{
                if(slot==SLOT_ACTION_BACK){
                    openMainMenu(player,0);
                    return;
                }
                if(slot!=SLOT_TP&&slot!=SLOT_KICK&&slot!=SLOT_UUID&&slot!=SLOT_MODS&&slot!=SLOT_HISTORY)return;
                final Player target=Bukkit.getPlayer(menu.target);
                if(target==null){
                    player.sendMessage(inst.getMessage("target-offline"));
                    player.closeInventory();
                    return;
                }
                switch(slot){
                    case SLOT_TP->{
                        //Position lue sur la région du joueur visé (Folia)
                        ClientDetectorExtra.getServerImplementation().entity(target).run(()->player.teleportAsync(target.getLocation()));
                        player.sendMessage(inst.getMessage("teleported").replace("%player%",target.getName()));
                        player.closeInventory();
                    }
                    case SLOT_KICK->{
                        final Component kickMsg=text(msg("kicked-by-admin"));
                        ClientDetectorExtra.getServerImplementation().entity(target).run(()->target.kick(kickMsg));
                        player.sendMessage(inst.getMessage("kick-done").replace("%player%",target.getName()));
                        player.closeInventory();
                    }
                    case SLOT_UUID->{
                        player.sendMessage(inst.getComponent("uuid-copy",Map.of(
                                "%player%",target.getName(),"%uuid%",target.getUniqueId().toString())));
                        player.closeInventory();
                    }
                    case SLOT_MODS->openModsMenu(player,target);
                    case SLOT_HISTORY->openHistoryMenu(player,target);
                    default->{}
                }
            }
            case MODS,HISTORY->{
                if(slot!=SLOT_BACK)return;
                final Player target=Bukkit.getPlayer(menu.target);
                if(target!=null)openActionMenu(player,target);
                else openMainMenu(player,0);
            }
        }
    }
}
