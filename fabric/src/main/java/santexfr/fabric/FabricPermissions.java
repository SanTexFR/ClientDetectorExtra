package santexfr.fabric;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;

/**
 * Permissions : utilise fabric-permissions-api (LuckPerms...) s'il est installé, sinon le niveau d'opérateur.
 * Recherche par réflexion pour ne pas dépendre d'une version précise de l'API.
 */
final class FabricPermissions{
    private static Method check;
    private static boolean resolved;

    private FabricPermissions(){}

    /**
     * @param opDefault true : sans plugin de permissions, il faut être opérateur ; false : refusé par défaut
     */
    static boolean has(@NotNull ServerPlayer p,@NotNull String permission,boolean opDefault){
        return has(p.createCommandSourceStack(),permission,opDefault);
    }

    static boolean has(@NotNull CommandSourceStack source,@NotNull String permission,boolean opDefault){
        final boolean fallback=opDefault&&source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        final Method m=method();
        if(m==null)return fallback;
        try{
            return (boolean)m.invoke(null,source,permission,fallback);
        }catch(Throwable t){
            return fallback;
        }
    }

    /** Permissions.check(SharedSuggestionProvider|CommandSourceStack, String, boolean) */
    private static synchronized Method method(){
        if(resolved)return check;
        resolved=true;
        try{
            final Class<?> c=Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
            for(final Method m:c.getMethods()){
                final Class<?>[] t=m.getParameterTypes();
                if(m.getName().equals("check")&&t.length==3&&t[0].isAssignableFrom(CommandSourceStack.class)
                        &&t[1]==String.class&&t[2]==boolean.class){
                    check=m;
                    break;
                }
            }
        }catch(Throwable ignored){}
        return check;
    }
}
