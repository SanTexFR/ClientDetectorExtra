package santexfr.fabric;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.api.HistoryEntry;
import santexfr.common.HistoryManager;
import santexfr.common.HistoryService;
import santexfr.common.VerdictStore;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Menus Fabric (coffres côté serveur, aucun mod requis côté client). Les objets ne peuvent pas être pris :
 * chaque clic est intercepté et traité selon le menu et le numéro de slot.
 */
final class FabricMenu extends ChestMenu{
    private static final int ITEMS_PER_PAGE=45;
    private static final int SLOT_PREVIOUS=45,SLOT_BACK=49,SLOT_NEXT=53;
    private static final int SLOT_TP=10,SLOT_KICK=11,SLOT_UUID=12,SLOT_MODS=14,SLOT_HISTORY=15,SLOT_ACTION_BACK=16;

    private enum Type{MAIN,PLAYERS,ACTIONS,MODS,HISTORY}

    private final Type type;
    private final int page;
    private final @Nullable String brand;
    private final @Nullable UUID target;
    private final Map<Integer,String> slots;

    private FabricMenu(int id,Inventory inventory,SimpleContainer container,Type type,int page,@Nullable String brand,
                       @Nullable UUID target,Map<Integer,String> slots){
        super(MenuType.GENERIC_9x6,id,inventory,container,6);
        this.type=type;
        this.page=page;
        this.brand=brand;
        this.target=target;
        this.slots=slots;
    }

    //OUVERTURE

    private static void open(@NotNull ServerPlayer viewer,@NotNull Component title,@NotNull SimpleContainer container,@NotNull Type type,
                             int page,@Nullable String brand,@Nullable UUID target,@NotNull Map<Integer,String> slots){
        viewer.openMenu(new SimpleMenuProvider((id,inv,player)->new FabricMenu(id,inv,container,type,page,brand,target,slots),title));
    }

    private static FabricMessages msg(){
        return ClientDetectorFabric.get().messages();
    }

    /** Objet avec nom et lore (MiniMessage), sans l'italique par défaut de Minecraft. */
    private static @NotNull ItemStack item(@NotNull Item item,@NotNull Component name,@NotNull List<Component> lore){
        final ItemStack stack=new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME,name.copy().withStyle(s->s.withItalic(false)));
        if(!lore.isEmpty())stack.set(DataComponents.LORE,new ItemLore(lore.stream().map(c->(Component)c.copy().withStyle(s->s.withItalic(false))).toList()));
        return stack;
    }

    private static @NotNull ItemStack item(@NotNull Item item,@NotNull String key){
        return item(item,msg().get(key,false),List.of());
    }

    private static void navigation(@NotNull SimpleContainer c,int page,int total,boolean back){
        if(page>0)c.setItem(SLOT_PREVIOUS,item(Items.ARROW,"gui-previous-page"));
        if(back)c.setItem(SLOT_BACK,item(Items.BARRIER,"gui-back-button"));
        if((page+1)*ITEMS_PER_PAGE<total)c.setItem(SLOT_NEXT,item(Items.ARROW,"gui-next-page"));
    }

    static void openMain(@NotNull ServerPlayer viewer,int page){
        final Map<String,Integer> counts=new TreeMap<>();
        for(final ServerPlayer p:viewer.level().getServer().getPlayerList().getPlayers())counts.merge(FabricDetector.brand(p),1,Integer::sum);
        final List<String> brands=new ArrayList<>(counts.keySet());
        page=Math.max(0,page);
        final SimpleContainer c=new SimpleContainer(54);
        final Map<Integer,String> slots=new HashMap<>();
        final int start=page*ITEMS_PER_PAGE;
        for(int i=start;i<Math.min(start+ITEMS_PER_PAGE,brands.size());i++){
            final String b=brands.get(i);
            final List<Component> lore=new ArrayList<>();
            for(final String line:msg().rawList("gui-client-lore"))lore.add(msg().format(line,"%count%",String.valueOf(counts.get(b))));
            c.setItem(i-start,item(Items.BOOK,msg().format("<aqua>%brand%","%brand%",b),lore));
            slots.put(i-start,b);
        }
        navigation(c,page,brands.size(),false);
        open(viewer,msg().get("gui-main-title",false,"%page%",String.valueOf(page+1)),c,Type.MAIN,page,null,null,slots);
    }

    static void openPlayers(@NotNull ServerPlayer viewer,@NotNull String brand,int page){
        final List<ServerPlayer> players=new ArrayList<>();
        for(final ServerPlayer p:viewer.level().getServer().getPlayerList().getPlayers())if(FabricDetector.brand(p).equals(brand))players.add(p);
        page=Math.max(0,page);
        final SimpleContainer c=new SimpleContainer(54);
        final Map<Integer,String> slots=new HashMap<>();
        final int start=page*ITEMS_PER_PAGE;
        for(int i=start;i<Math.min(start+ITEMS_PER_PAGE,players.size());i++){
            final ServerPlayer p=players.get(i);
            final List<Component> lore=new ArrayList<>();
            for(final String line:msg().rawList("gui-player-lore"))
                lore.add(msg().format(line,"%uuid%",p.getStringUUID(),"%is_bedrock%",msg().plain(FabricDetector.isBedrock(p)?"bool-yes":"bool-no"),
                        "%verdict%",msg().plain("verdict-"+VerdictStore.get(p.getUUID()).name().toLowerCase(Locale.ROOT))));
            final ItemStack head=item(Items.PLAYER_HEAD,msg().format("<yellow>%player%","%player%",p.getPlainTextName()),lore);
            head.set(DataComponents.PROFILE,ResolvableProfile.createResolved(p.getGameProfile()));
            c.setItem(i-start,head);
            slots.put(i-start,p.getStringUUID());
        }
        navigation(c,page,players.size(),true);
        open(viewer,msg().get("gui-sub-title",false,"%brand%",brand,"%page%",String.valueOf(page+1)),c,Type.PLAYERS,page,brand,null,slots);
    }

    static void openActions(@NotNull ServerPlayer viewer,@NotNull ServerPlayer target){
        final SimpleContainer c=new SimpleContainer(54);
        c.setItem(SLOT_TP,item(Items.ENDER_PEARL,"gui-action-teleport"));
        c.setItem(SLOT_KICK,item(Items.IRON_DOOR,"gui-action-kick"));
        c.setItem(SLOT_UUID,item(Items.NAME_TAG,"gui-action-uuid"));
        c.setItem(SLOT_MODS,item(Items.COMMAND_BLOCK,"gui-action-mods"));
        c.setItem(SLOT_HISTORY,item(Items.CLOCK,"gui-action-history"));
        c.setItem(SLOT_ACTION_BACK,item(Items.BARRIER,"gui-back-button"));
        open(viewer,msg().get("gui-action-title",false,"%player%",target.getPlainTextName()),c,Type.ACTIONS,0,null,target.getUUID(),Map.of());
    }

    static void openMods(@NotNull ServerPlayer viewer,@NotNull ServerPlayer target){
        final SimpleContainer c=new SimpleContainer(54);
        final List<String> mods=FabricDetector.modsDisplay(target);
        if(mods.isEmpty())c.setItem(22,item(Items.PAPER,msg().get("mods-empty",false,"%player%",target.getPlainTextName()),List.of()));
        else for(int i=0;i<Math.min(ITEMS_PER_PAGE,mods.size());i++)c.setItem(i,item(Items.PAPER,msg().format("<white>%mod%","%mod%",mods.get(i)),List.of()));
        c.setItem(SLOT_BACK,item(Items.BARRIER,"gui-back-button"));
        open(viewer,msg().get("gui-mods-title",false,"%player%",target.getPlainTextName()),c,Type.MODS,0,null,target.getUUID(),Map.of());
    }

    static void openHistory(@NotNull ServerPlayer viewer,@NotNull ServerPlayer target){
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        final HistoryManager history=HistoryService.get();
        final UUID viewerId=viewer.getUUID();
        final UUID targetId=target.getUUID();
        final String targetName=target.getPlainTextName();
        plugin.runAsync(()->{
            final List<HistoryEntry> entries=history==null?List.of():history.getHistory(targetName,ITEMS_PER_PAGE);
            plugin.runSync(()->{
                final ServerPlayer v=FabricDetector.player(viewerId);
                if(v==null)return;
                final SimpleContainer c=new SimpleContainer(54);
                final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
                if(entries.isEmpty()){
                    c.setItem(22,item(Items.PAPER,msg().get(history==null?"history-disabled":"history-empty",false),List.of()));
                }else{
                    for(int i=0;i<entries.size();i++){
                        final HistoryEntry e=entries.get(i);
                        c.setItem(i,item(Items.MAP,msg().format("<aqua>%brand%","%brand%",e.brand()),List.of(
                                msg().format("<gray>%date%","%date%",fmt.format(new Date(e.time()))),
                                msg().format("<gray>Bedrock: <white>%b%","%b%",msg().plain(e.bedrock()?"bool-yes":"bool-no")))));
                    }
                }
                c.setItem(SLOT_BACK,item(Items.BARRIER,"gui-back-button"));
                open(v,msg().get("gui-history-title",false,"%player%",targetName),c,Type.HISTORY,0,null,targetId,Map.of());
            });
        });
    }

    //CLICS

    @Override
    public void clicked(int slot,int button,@NotNull ContainerInput input,@NotNull Player player){
        //Aucun objet ne bouge : on traite le clic puis on resynchronise le client
        sendAllDataToRemote();
        if(!(player instanceof ServerPlayer viewer)||slot<0||slot>=54)return;
        final ClientDetectorFabric plugin=ClientDetectorFabric.get();
        //Ouvrir un autre menu depuis un clic : au tick suivant, pour ne pas fermer celui-ci en plein traitement
        plugin.runSync(()->handle(viewer,slot));
    }

    private void handle(@NotNull ServerPlayer viewer,int slot){
        //Menu fermé ou remplacé entre le clic et son traitement : on ne rouvre rien
        if(viewer.containerMenu!=this)return;
        switch(type){
            case MAIN->{
                if(slot==SLOT_PREVIOUS)openMain(viewer,page-1);
                else if(slot==SLOT_NEXT)openMain(viewer,page+1);
                else if(slots.containsKey(slot))openPlayers(viewer,slots.get(slot),0);
            }
            case PLAYERS->{
                if(brand==null)return;
                if(slot==SLOT_PREVIOUS)openPlayers(viewer,brand,page-1);
                else if(slot==SLOT_NEXT)openPlayers(viewer,brand,page+1);
                else if(slot==SLOT_BACK)openMain(viewer,0);
                else if(slots.containsKey(slot)){
                    final ServerPlayer t=FabricDetector.player(UUID.fromString(slots.get(slot)));
                    if(t!=null)openActions(viewer,t);
                    else viewer.sendSystemMessage(msg().get("target-offline",true));
                }
            }
            case ACTIONS->{
                if(slot==SLOT_ACTION_BACK){
                    openMain(viewer,0);
                    return;
                }
                if(slot!=SLOT_TP&&slot!=SLOT_KICK&&slot!=SLOT_UUID&&slot!=SLOT_MODS&&slot!=SLOT_HISTORY)return;
                final ServerPlayer t=target==null?null:FabricDetector.player(target);
                if(t==null){
                    viewer.sendSystemMessage(msg().get("target-offline",true));
                    viewer.closeContainer();
                    return;
                }
                switch(slot){
                    case SLOT_TP->{
                        viewer.teleportTo(t.level(),t.getX(),t.getY(),t.getZ(),Set.of(),t.getYRot(),t.getXRot(),false);
                        viewer.sendSystemMessage(msg().get("teleported",true,"%player%",t.getPlainTextName()));
                        viewer.closeContainer();
                    }
                    case SLOT_KICK->{
                        t.connection.disconnect(msg().get("kicked-by-admin",false));
                        viewer.sendSystemMessage(msg().get("kick-done",true,"%player%",t.getPlainTextName()));
                        viewer.closeContainer();
                    }
                    case SLOT_UUID->{
                        viewer.sendSystemMessage(msg().get("uuid-copy",true,"%player%",t.getPlainTextName(),"%uuid%",t.getStringUUID()));
                        viewer.closeContainer();
                    }
                    case SLOT_MODS->openMods(viewer,t);
                    case SLOT_HISTORY->openHistory(viewer,t);
                    default->{}
                }
            }
            case MODS,HISTORY->{
                if(slot!=SLOT_BACK)return;
                final ServerPlayer t=target==null?null:FabricDetector.player(target);
                if(t!=null)openActions(viewer,t);
                else openMain(viewer,0);
            }
        }
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player,int index){
        return ItemStack.EMPTY;
    }
}
