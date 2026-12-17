package santexfr.common;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YamlConfigUpdaterTest{
    private static final String DEFAULTS="""
            # Debug
            debug: false
            language: fr
            # Nouvelle option
            newkey: 5
            brand-aliases:
              lunar: "Lunar Client"
              fabric: "Fabric"
            blacklist:
              enabled: true
              # Délai
              kick-delay-seconds: 5
              actions:
                - "NOTIFY"
            rules:
              - name: "a"
                brand: ["x", "y"]
            """;

    @Test
    void addsMissingKeysKeepsUserValuesAndComments(){
        final String user="""
                # mon commentaire
                debug: true
                language: en
                brand-aliases:
                  lunar: "Lunar"
                blacklist:
                  enabled: false
                  actions:
                    - "KICK"
                rules:
                  - name: "mine"
                    brand: ["z"]
                """;
        final List<String> added=new ArrayList<>();
        final String out=YamlConfigUpdater.updateText(user,DEFAULTS,added);
        assertEquals(List.of("newkey","blacklist.kick-delay-seconds"),added);
        assertNotNull(out);
        assertTrue(out.contains("# mon commentaire"));
        assertTrue(out.contains("# Nouvelle option"));
        assertTrue(out.contains("# Délai"));

        final Map<?,?> map=new Yaml().load(out);
        assertEquals(true,map.get("debug"));
        assertEquals("en",map.get("language"));
        assertEquals(5,map.get("newkey"));
        assertEquals(Map.of("lunar","Lunar"),map.get("brand-aliases"));
        final Map<?,?> bl=(Map<?,?>)map.get("blacklist");
        assertEquals(false,bl.get("enabled"));
        assertEquals(5,bl.get("kick-delay-seconds"));
        assertEquals(List.of("KICK"),bl.get("actions"));
        assertEquals(1,((List<?>)map.get("rules")).size());
        assertEquals("mine",((Map<?,?>)((List<?>)map.get("rules")).get(0)).get("name"));
        //L'ordre du fichier par défaut est respecté : newkey arrive après language
        assertTrue(out.indexOf("newkey")>out.indexOf("language")&&out.indexOf("newkey")<out.indexOf("brand-aliases"));
    }

    @Test
    void nothingToDoReturnsNull(){
        final List<String> added=new ArrayList<>();
        assertNull(YamlConfigUpdater.updateText(DEFAULTS,DEFAULTS,added));
        assertTrue(added.isEmpty());
    }
}
