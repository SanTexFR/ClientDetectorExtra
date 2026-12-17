package santexfr.fabric;

import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Permissions : fabric-permissions-api (LuckPerms...) s'il est installé, sinon l'API de permissions de Fabric API,
 * avec le niveau d'opérateur "gamemaster" par défaut. Une permission "clientdetector.admin" devient le nœud
 * clientdetector:admin.
 */
final class FabricPermissions{
    private static Method luckoCheck;
    private static boolean resolved;

    private FabricPermissions(){}

    /** Condition d'accès d'une commande : Fabric API n'accepte que ses propres prédicats de permission. */
    static @NotNull Predicate<CommandSourceStack> commandRequirement(@NotNull String permission){
        return PermissionPredicates.require(node(permission),PermissionLevel.GAMEMASTERS);
    }

    /**
     * @param opDefault true : sans plugin de permissions, il faut être opérateur ; false : refusé par défaut
     */
    static boolean has(@NotNull ServerPlayer p,@NotNull String permission,boolean opDefault){
        return has(p.createCommandSourceStack(),permission,opDefault);
    }

    static boolean has(@NotNull CommandSourceStack source,@NotNull String permission,boolean opDefault){
        final Method m=luckoMethod();
        if(m!=null){
            try{
                final boolean fallback=opDefault&&((PermissionContextOwner)source).checkPermission(node(permission),PermissionLevel.GAMEMASTERS);
                return (boolean)m.invoke(null,source,permission,fallback);
            }catch(Throwable ignored){}
        }
        final PermissionContextOwner owner=(PermissionContextOwner)source;
        return opDefault?owner.checkPermission(node(permission),PermissionLevel.GAMEMASTERS):owner.checkPermission(node(permission),false);
    }

    /** "clientdetector.bypass.blacklist" -> clientdetector:bypass.blacklist ; "ns:path" tel quel. */
    static @NotNull Identifier node(@NotNull String permission){
        final String p=permission.toLowerCase(Locale.ROOT).trim();
        if(p.contains(":"))return Identifier.parse(p);
        final int dot=p.indexOf('.');
        return dot>0?Identifier.fromNamespaceAndPath(p.substring(0,dot),p.substring(dot+1)):Identifier.fromNamespaceAndPath("clientdetector",p);
    }

    /** Permissions.check(SharedSuggestionProvider|CommandSourceStack, String, boolean) de fabric-permissions-api. */
    private static synchronized Method luckoMethod(){
        if(resolved)return luckoCheck;
        resolved=true;
        try{
            final Class<?> c=Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
            for(final Method m:c.getMethods()){
                final Class<?>[] t=m.getParameterTypes();
                if(m.getName().equals("check")&&t.length==3&&t[0].isAssignableFrom(CommandSourceStack.class)
                        &&t[1]==String.class&&t[2]==boolean.class){
                    luckoCheck=m;
                    break;
                }
            }
        }catch(Throwable ignored){}
        return luckoCheck;
    }
}
