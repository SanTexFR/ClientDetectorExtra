package santexfr.common.rules;

import org.junit.jupiter.api.Test;
import santexfr.common.VerdictStore;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class RuleTest{
    private static Rule rule(Object... kv){
        final Map<String,Object> map=new LinkedHashMap<>();
        for(int i=0;i<kv.length;i+=2)map.put((String)kv[i],kv[i+1]);
        return Rule.parse(map);
    }

    private static RuleContext ctx(String brand,Set<String> ns,List<String> mods){
        return new RuleContext(brand,false,ns,mods,null);
    }

    @Test
    void brandKeywordIsCaseInsensitiveContains(){
        final Rule r=rule("name","cheat","brand",List.of("meteor"),"verdict","cheat","punish",true);
        assertNotNull(r.match(ctx("Meteor-Client",Set.of(),List.of())));
        assertNull(r.match(ctx("fabric",Set.of(),List.of())));
        assertEquals(VerdictStore.Level.CHEAT,r.verdict);
        assertTrue(r.punish);
    }

    @Test
    void brandRegexMatchesWholeBrand(){
        final Rule r=rule("brand",List.of("regex:^lunarclient:v2\\.21\\.33-2612$"));
        assertNotNull(r.match(ctx("lunarclient:v2.21.33-2612",Set.of(),List.of())));
        assertNull(r.match(ctx("lunarclient:v2.21.34-2612",Set.of(),List.of())));
    }

    @Test
    void invalidPatternsNeverMatchEveryone(){
        assertNull(rule("brand",List.of("regex:(foo"),"punish",true),"regex invalide : règle ignorée");
        assertNull(rule("brand",List.of(""),"punish",true),"motif vide : règle ignorée");
        assertNull(rule("brand-not",List.of("regex:[a-"),"punish",true));
        assertNull(rule("mods",List.of("")));
    }

    @Test
    void whitelistWithBrandNot(){
        final Rule r=rule("brand-not",List.of("vanilla","fabric"));
        assertNull(r.match(ctx("fabric",Set.of(),List.of())));
        assertNotNull(r.match(ctx("meteor",Set.of(),List.of())));
    }

    @Test
    void fakeVanillaNeedsChannels(){
        final Rule r=rule("brand",List.of("regex:^(vanilla|minecraft)$"),"channels-any",List.of("*"));
        assertTrue(r.needsMods());
        assertNull(r.match(ctx("vanilla",Set.of(),List.of())));
        assertNotNull(r.match(ctx("vanilla",Set.of("fabric"),List.of())));
        assertNull(r.match(ctx("fabric",Set.of("fabric"),List.of())));
    }

    @Test
    void channelGlobsAndNone(){
        final Rule r=rule("brand",List.of("lunarclient"),"channels-none",List.of("lunar*"));
        assertNotNull(r.match(ctx("lunarclient:1.0",Set.of("fabric"),List.of())));
        assertNull(r.match(ctx("lunarclient:1.0",Set.of("lunar"),List.of())));
        assertNull(r.match(ctx("lunarclient:1.0",Set.of("lunarclient"),List.of())));
    }

    @Test
    void modsReturnMatchedModsAsDetail(){
        final Rule r=rule("mods",List.of("xray","freecam"));
        assertEquals("XRay, Freecam",r.match(ctx("fabric",Set.of(),List.of("XRay","Freecam","Sodium"))));
        assertNull(r.match(ctx("fabric",Set.of(),List.of("Sodium"))));
    }

    @Test
    void bedrockAndProbeConditions(){
        final Rule geyser=rule("brand",List.of("geyser"),"bedrock",false);
        assertNotNull(geyser.match(new RuleContext("Geyser",false,Set.of(),List.of(),null)));
        assertNull(geyser.match(new RuleContext("Geyser",true,Set.of(),List.of(),null)));

        final Rule prot=rule("probe","protected","verdict","protected");
        assertTrue(prot.needsProbe());
        assertNotNull(prot.match(new RuleContext("fabric",false,Set.of(),List.of(),Rule.Probe.PROTECTED)));
        assertNull(prot.match(new RuleContext("fabric",false,Set.of(),List.of(),Rule.Probe.CLEAN)));
    }

    @Test
    void enginePhasesAndFireOnce(){
        final UUID id=UUID.randomUUID();
        final List<Rule> rules=List.of(
                rule("name","brand","brand",List.of("meteor")),
                rule("name","mods","mods",List.of("xray")),
                rule("name","probe","probe","detected"),
                rule("name","off","enabled",false,"brand",List.of("meteor")));
        final RuleContext c=new RuleContext("meteor",false,Set.of(),List.of("xray"),Rule.Probe.DETECTED);

        assertEquals(List.of("brand"),names(RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.JOIN)));
        assertEquals(List.of("mods"),names(RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.MODS)));
        assertEquals(List.of("probe"),names(RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.PROBE)));
        assertTrue(RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.PROBE).isEmpty());
        RuleEngine.clear(id);
        assertEquals(List.of("brand"),names(RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.JOIN)));
    }

    private static List<String> names(List<RuleEngine.Match> matches){
        return matches.stream().map(m->m.rule().name).toList();
    }

    @Test
    void migrationFromDefault140Config(){
        final MapConfig c=new MapConfig()
                .set("blacklist.mode","blacklist")
                .set("blacklist.allowed-brands",List.of("vanilla","fabric"))
                .set("blacklist.restricted-brands",List.of("meteor","wurst"))
                .set("blacklist.restricted-mods",List.of("xray"))
                .set("detection.spoof-check",true)
                .set("detection.punish-spoof",true)
                .set("detection.spoof-brands",List.of("^CB$=Fake CheatBreaker"))
                .set("detection.require-channels.enabled",false)
                .set("detection.require-channels.rules",List.of("feather=feather"))
                .set("detection.fake-geyser-check",true)
                .set("detection.blank-brand-check",false)
                .set("detection.hider-mods",List.of("opsec"));
        assertTrue(RuleMigration.needed(c,false));
        assertFalse(RuleMigration.needed(c,true));
        assertFalse(RuleMigration.needed(new MapConfig().set("debug",true),false));

        final List<Map<String,Object>> maps=RuleMigration.convert(c);
        final Map<String,Rule> rules=new LinkedHashMap<>();
        for(final Map<String,Object> m:maps)rules.put((String)m.get("name"),Rule.parse(m));

        assertTrue(rules.get("cheat-clients").enabled);
        assertFalse(rules.get("whitelist").enabled);
        assertNotNull(rules.get("cheat-clients").match(ctx("Wurst",Set.of(),List.of())));
        assertNotNull(rules.get("cheat-mods").match(ctx("fabric",Set.of(),List.of("XRay"))));
        assertTrue(rules.get("fake-vanilla").punish);
        assertNotNull(rules.get("fake-vanilla").match(ctx("vanilla",Set.of("fabric"),List.of())));
        assertNotNull(rules.get("spoof-fake-cheatbreaker").match(ctx("CB",Set.of(),List.of())));
        assertFalse(rules.get("fake-feather").enabled);
        assertNotNull(rules.get("fake-feather").match(ctx("feather",Set.of(),List.of())));
        assertNull(rules.get("fake-feather").match(ctx("feather",Set.of("feather"),List.of())));
        assertFalse(rules.get("blank-brand").enabled);
        assertNotNull(rules.get("hider-mods").match(ctx("fabric",Set.of(),List.of("opsec"))));
    }

    @Test
    void migrationDropsRulesWithEmptyLists(){
        final MapConfig c=new MapConfig().set("blacklist.restricted-brands",List.of()).set("blacklist.mode","blacklist");
        final List<String> names=RuleMigration.convert(c).stream().map(m->(String)m.get("name")).toList();
        assertFalse(names.contains("cheat-clients"));
        assertFalse(names.contains("whitelist"));
        assertFalse(names.contains("cheat-mods"));
        assertTrue(names.contains("fake-vanilla"));
    }
}
