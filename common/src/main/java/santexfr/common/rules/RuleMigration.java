package santexfr.common.rules;

import org.jetbrains.annotations.NotNull;
import santexfr.common.ConfigSource;

import java.util.*;

/**
 * Convertit une config 1.4.0 (listes blacklist/whitelist, options de détection) en règles 1.5.0,
 * en reprenant les valeurs de l'utilisateur. Les anciennes clés sont listées dans {@link #LEGACY_KEYS}.
 */
public final class RuleMigration{
    /** Clés de la 1.4.0 remplacées par les règles. */
    public static final List<String> LEGACY_KEYS=List.of(
            "blacklist.mode","blacklist.allowed-brands","blacklist.restricted-brands","blacklist.restricted-mods",
            "detection.spoof-check","detection.punish-spoof","detection.spoof-brands","detection.require-channels",
            "detection.fake-geyser-check","detection.blank-brand-check","detection.hider-mods");

    private RuleMigration(){}

    /** true si la config contient des anciennes clés et pas encore de règles. */
    public static boolean needed(@NotNull ConfigSource c,boolean hasRules){
        if(hasRules)return false;
        for(final String key:LEGACY_KEYS){
            if(c.getString(key,null)!=null||!c.getStringList(key).isEmpty()||!c.getKeys(key).isEmpty())return true;
        }
        return false;
    }

    /** Règles équivalentes à la config 1.4.0. */
    public static @NotNull List<Map<String,Object>> convert(@NotNull ConfigSource c){
        final List<Map<String,Object>> rules=new ArrayList<>();
        final boolean whitelist="whitelist".equalsIgnoreCase(c.getString("blacklist.mode","blacklist"));
        final boolean punishSpoof=c.getBoolean("detection.punish-spoof",false);

        rules.add(rule("cheat-clients",!whitelist,"brand",c.getStringList("blacklist.restricted-brands"),"cheat",true,"Cheat client"));
        rules.add(rule("whitelist",whitelist,"brand-not",c.getStringList("blacklist.allowed-brands"),"cheat",true,"Client not allowed"));
        rules.add(rule("cheat-mods",true,"mods",c.getStringList("blacklist.restricted-mods"),"cheat",true,"Forbidden mod"));

        final Map<String,Object> fakeVanilla=rule("fake-vanilla",c.getBoolean("detection.spoof-check",true),"brand",
                List.of("regex:^(vanilla|minecraft)$"),"suspect",punishSpoof,"Fake vanilla brand (mod channels)");
        fakeVanilla.put("channels-any",List.of("*"));
        rules.add(fakeVanilla);

        for(final String line:c.getStringList("detection.spoof-brands")){
            final int eq=line.lastIndexOf('=');
            final String regex=(eq>0?line.substring(0,eq):line).trim();
            final String label=eq>0?line.substring(eq+1).trim():regex;
            rules.add(rule("spoof-"+slug(label),true,"brand",List.of("regex:"+regex),"suspect",punishSpoof,label));
        }

        final boolean require=c.getBoolean("detection.require-channels.enabled",false);
        for(final String line:c.getStringList("detection.require-channels.rules")){
            final int eq=line.indexOf('=');
            if(eq<=0)continue;
            final String keyword=line.substring(0,eq).trim();
            final List<String> channels=new ArrayList<>();
            for(final String ch:line.substring(eq+1).split(","))if(!ch.isBlank())channels.add(ch.trim()+"*");
            final Map<String,Object> r=rule("fake-"+slug(keyword),require,"brand",List.of(keyword),"suspect",punishSpoof,"Fake "+keyword+" (no "+keyword+" channels)");
            r.put("channels-none",channels);
            rules.add(r);
        }

        final Map<String,Object> geyser=rule("fake-geyser",c.getBoolean("detection.fake-geyser-check",true),"brand",
                List.of("geyser"),"suspect",punishSpoof,"Fake Geyser player (not confirmed by Floodgate)");
        geyser.put("bedrock",false);
        rules.add(geyser);

        final boolean blank=c.getBoolean("detection.blank-brand-check",true);
        rules.add(rule("blank-brand",blank,"brand",List.of("regex:^$"),"suspect",punishSpoof,"Empty brand"));
        final Map<String,Object> variant=rule("vanilla-variant",blank,"brand",List.of("vanilla"),"suspect",punishSpoof,"Odd vanilla brand");
        variant.put("brand-not",List.of("regex:^vanilla$"));
        rules.add(variant);

        rules.add(rule("hider-mods",true,"mods",c.getStringList("detection.hider-mods"),"suspect",false,"Hider mod"));
        //Nouvelle en 1.5.0 : client qui bloque la sonde par panneau (seulement si la sonde est activée)
        final Map<String,Object> probe=new LinkedHashMap<>();
        probe.put("name","probe-protected");
        probe.put("probe","protected");
        probe.put("verdict","protected");
        probe.put("alert",false);
        probe.put("reason","Blocks the sign probe");
        rules.add(probe);
        //Une règle sans aucun motif correspondrait à tout le monde : on retire celles dont la liste est vide
        rules.removeIf(r->r.containsKey("brand")&&((List<?>)r.get("brand")).isEmpty()
                ||r.containsKey("brand-not")&&((List<?>)r.get("brand-not")).isEmpty()&&!r.containsKey("brand")
                ||r.containsKey("mods")&&((List<?>)r.get("mods")).isEmpty());
        //Nouveautés 1.5.0 : signatures téléchargées sur les listes de triche, points de risque sur les règles incertaines
        for(final Map<String,Object> r:rules){
            final String name=String.valueOf(r.get("name"));
            if(name.equals("cheat-clients"))addRemote(r,"brand");
            if(name.equals("cheat-mods"))addRemote(r,"mods");
            final int score=switch(name){
                case "blank-brand","vanilla-variant"->3;
                case "probe-protected"->4;
                case "fake-vanilla","fake-geyser","hider-mods"->5;
                default->name.startsWith("spoof-")||name.startsWith("fake-")?5:0;
            };
            if(score>0)r.put("score",score);
        }
        return rules;
    }

    @SuppressWarnings("unchecked")
    private static void addRemote(@NotNull Map<String,Object> rule,@NotNull String key){
        if(rule.get(key) instanceof List<?> list)((List<Object>)list).add("@remote");
    }

    private static @NotNull Map<String,Object> rule(String name,boolean enabled,String condition,List<String> values,String verdict,boolean punish,String reason){
        final Map<String,Object> r=new LinkedHashMap<>();
        r.put("name",name);
        r.put("enabled",enabled);
        r.put(condition,new ArrayList<>(values));
        r.put("verdict",verdict);
        r.put("punish",punish);
        r.put("reason",reason);
        return r;
    }

    private static @NotNull String slug(@NotNull String s){
        final String slug=s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("(^-|-$)","");
        return slug.isEmpty()?"rule":slug;
    }
}
