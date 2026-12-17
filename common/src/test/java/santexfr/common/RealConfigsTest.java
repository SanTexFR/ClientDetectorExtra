package santexfr.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.Yaml;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;
import santexfr.common.rules.RuleMigration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Tests sur les vrais fichiers du projet : configs par défaut, ancienne config 1.4.0, clés de langue. */
class RealConfigsTest{
    private static final Path ROOT=Path.of("..");
    private static final List<String> DEFAULT_CONFIGS=List.of(
            "paper/src/main/resources/config.yml",
            "velocity/src/main/resources/velocity-config.yml",
            "bungee/src/main/resources/bungee-config.yml",
            "fabric/src/main/resources/fabric-config.yml");

    private static Map<?,?> load(Path p)throws IOException{
        try(Reader r=Files.newBufferedReader(p,StandardCharsets.UTF_8)){
            return new Yaml().load(r);
        }
    }

    private static List<String> names(Settings s){
        return s.rules.stream().map(r->r.name).toList();
    }

    @Test
    void everyDefaultConfigParsesIntoSettings()throws IOException{
        for(final String file:DEFAULT_CONFIGS){
            final Settings s=new Settings(new YamlConfigSource(load(ROOT.resolve(file))));
            assertEquals(14,s.rules.size(),file+" : nombre de règles");
            assertEquals(s.rules.size(),new HashSet<>(names(s)).size(),file+" : noms de règles en double");
            assertFalse(s.brandAliases.isEmpty(),file+" : alias");
            assertFalse(s.actions.isEmpty(),file+" : actions");
            assertFalse(s.repeatActions.isEmpty(),file+" : récidive");
            assertTrue(s.blacklistEnabled,file);
            //Les règles par défaut doivent détecter un client de triche et laisser passer vanilla
            final List<RuleEngine.Match> cheat=RuleEngine.test(s.rules,new RuleContext("meteor-client",false,Set.of(),List.of(),null),RuleEngine.Phase.MODS);
            assertTrue(cheat.stream().anyMatch(m->m.rule().name.equals("cheat-clients")),file);
            assertTrue(RuleEngine.test(s.rules,new RuleContext("vanilla",false,Set.of(),List.of(),null),RuleEngine.Phase.MODS).isEmpty(),file+" : vanilla sans canal doit passer");
            assertTrue(RuleEngine.test(s.rules,new RuleContext("fabric",false,Set.of("fabric","voicechat"),List.of("fabric","voicechat"),null),RuleEngine.Phase.MODS).isEmpty(),file+" : fabric légitime doit passer");
            assertFalse(RuleEngine.test(s.rules,new RuleContext("vanilla",false,Set.of("fabric"),List.of("fabric"),null),RuleEngine.Phase.MODS).isEmpty(),file+" : faux vanilla");
        }
    }

    @Test
    void probeKeysAndGraduatedStepsOnServerPlatforms()throws IOException{
        for(final String file:List.of("paper/src/main/resources/config.yml","fabric/src/main/resources/fabric-config.yml")){
            final Settings s=new Settings(new YamlConfigSource(load(ROOT.resolve(file))));
            assertEquals(29,s.signProbeKeys.size(),file+" : clés de sonde");
            assertTrue(s.signProbeKeys.keySet().stream().anyMatch(k->k.startsWith("keybind:")),file);
            assertFalse(s.signProbeEnabled,file+" : sonde désactivée par défaut");
        }
        for(final String file:DEFAULT_CONFIGS){
            final Settings s=new Settings(new YamlConfigSource(load(ROOT.resolve(file))));
            assertEquals(List.of(1,2,3),new ArrayList<>(s.graduatedSteps.keySet()),file+" : étapes graduées");
        }
    }

    @Test
    void realConfig140IsConvertedToEquivalentRules()throws IOException{
        final Map<?,?> old=load(Path.of("src/test/resources/legacy/config-1.4.0.yml"));
        final YamlConfigSource source=new YamlConfigSource(old);
        assertTrue(RuleMigration.needed(source,old.containsKey("rules")));
        final List<Map<String,Object>> maps=RuleMigration.convert(source);
        final List<Rule> rules=new ArrayList<>();
        for(final Map<String,Object> m:maps){
            final Rule r=Rule.parse(m);
            assertNotNull(r,"règle invalide : "+m);
            rules.add(r);
        }
        final Set<String> names=new HashSet<>();
        for(final Rule r:rules)assertTrue(names.add(r.name),"nom en double : "+r.name);
        //Même comportement que la 1.4.0 par défaut
        assertFalse(RuleEngine.test(rules,new RuleContext("Wurst",false,Set.of(),List.of(),null),RuleEngine.Phase.MODS).isEmpty());
        assertFalse(RuleEngine.test(rules,new RuleContext("fabric",false,Set.of(),List.of("LiquidBounce"),null),RuleEngine.Phase.MODS).isEmpty());
        assertFalse(RuleEngine.test(rules,new RuleContext("lunarclient:v2.21.33-2612",false,Set.of(),List.of(),null),RuleEngine.Phase.MODS).isEmpty());
        assertTrue(RuleEngine.test(rules,new RuleContext("vanilla",false,Set.of(),List.of(),null),RuleEngine.Phase.MODS).isEmpty());
        assertTrue(RuleEngine.test(rules,new RuleContext("fabric",false,Set.of("fabric"),List.of("fabric","sodium"),null),RuleEngine.Phase.MODS).isEmpty());
    }

    @Test
    void config104HasNothingToMigrateButStillParses()throws IOException{
        final Map<?,?> old=load(Path.of("src/test/resources/legacy/config-1.0.4.yml"));
        final YamlConfigSource source=new YamlConfigSource(old);
        //1.0.4 avait déjà une blacklist : elle doit être convertie
        assertTrue(RuleMigration.needed(source,false));
        assertFalse(RuleMigration.convert(source).isEmpty());
    }

    @Test
    void yamlUpdaterBringsBackMissingSectionsOnRealConfigs(@TempDir Path dir)throws IOException{
        for(final String file:List.of("velocity/src/main/resources/velocity-config.yml","fabric/src/main/resources/fabric-config.yml",
                "bungee/src/main/resources/bungee-config.yml")){
            final Path def=ROOT.resolve(file);
            final Map<String,Object> user=new LinkedHashMap<>();
            for(final Map.Entry<?,?> e:load(def).entrySet())user.put(String.valueOf(e.getKey()),e.getValue());
            user.remove("history");
            user.remove("network");
            user.put("debug",true);
            final Path cfg=dir.resolve("config.yml");
            Files.writeString(cfg,new Yaml().dump(user),StandardCharsets.UTF_8);
            final List<String> added;
            try(InputStream in=Files.newInputStream(def)){
                added=YamlConfigUpdater.update(cfg.toFile(),in);
            }
            assertTrue(added.contains("history")&&added.contains("network"),file+" : "+added);
            final Map<?,?> merged=load(cfg);
            assertEquals(true,merged.get("debug"),file+" : valeur utilisateur conservée");
            assertTrue(merged.get("history") instanceof Map,file);
            assertTrue(Files.exists(dir.resolve("config.old.yml")));
            assertEquals(14,new Settings(new YamlConfigSource(merged)).rules.size(),file);
        }
    }

    /** Toutes les clés de message écrites en dur dans le code existent dans le fichier de langue anglais. */
    @Test
    void everyMessageKeyUsedInCodeExists()throws IOException{
        final Map<?,?> en=(Map<?,?>)load(Path.of("src/main/resources/lang/en.yml")).get("messages");
        final Pattern call=Pattern.compile("(?:getRawMessage|getMessage|getMessageList|getComponent|\\.raw|\\.rawList|\\.plain|messages\\(\\)\\.get|\\bm\\.get|msg\\(\\)\\.get|\\bmsg|item)\\(\\s*\"([a-z0-9-]+)\"\\s*[,)]");
        final Set<String> missing=new TreeSet<>();
        try(Stream<Path> files=Files.walk(ROOT)){
            for(final Path p:files.filter(f->f.toString().endsWith(".java")&&f.toString().contains("src"+File.separator+"main")).toList()){
                final Matcher m=call.matcher(Files.readString(p,StandardCharsets.UTF_8));
                while(m.find())if(!en.containsKey(m.group(1)))missing.add(m.group(1)+" ("+p.getFileName()+")");
            }
        }
        //Clés construites dynamiquement
        for(final String level:List.of("clean","protected","suspect","cheat"))if(!en.containsKey("verdict-"+level))missing.add("verdict-"+level);
        for(final String type:List.of("join","change","blacklist","unknown"))if(!en.containsKey("webhook-embed-"+type+"-title"))missing.add("webhook-embed-"+type+"-title");
        for(final String f:List.of("player","uuid","client","bedrock","mods","mods-count","old","new","reason","strike","verdict"))
            if(!en.containsKey("webhook-field-"+f))missing.add("webhook-field-"+f);
        assertTrue(missing.isEmpty(),"Clés manquantes : "+missing);
    }
}
