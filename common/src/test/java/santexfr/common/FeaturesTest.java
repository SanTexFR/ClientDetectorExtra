package santexfr.common;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import santexfr.common.rules.Rule;
import santexfr.common.rules.RuleContext;
import santexfr.common.rules.RuleEngine;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Mode observation, score de risque, signatures distantes, /cdetect why, résumé Discord, tableau de bord. */
class FeaturesTest{
    @TempDir
    Path dir;

    /** Plateforme de test : réglages en mémoire. */
    private final class TestPlatform implements Platform{
        Settings settings;

        TestPlatform(Map<String,Object> config){
            settings=new Settings(new YamlConfigSource(config));
        }

        @Override
        public @NotNull Logger logger(){
            return Logger.getLogger("test");
        }

        @Override
        public @NotNull File dataFolder(){
            return dir.toFile();
        }

        @Override
        public @NotNull Settings settings(){
            return settings;
        }

        @Override
        public void runAsync(@NotNull Runnable task){
            task.run();
        }

        @Override
        public @NotNull String baseBrand(@NotNull String rawBrand){
            return rawBrand;
        }
    }

    /** Ce que la plateforme reçoit de Detections. */
    private static final class RecordingSink implements Detections.Sink{
        final List<String> events=new ArrayList<>();

        @Override
        public void flag(@NotNull VerdictStore.Level level,@NotNull String reason){
            events.add("flag:"+level);
        }

        @Override
        public void punish(@NotNull String detail,@NotNull String template){
            events.add("punish:"+detail);
        }

        @Override
        public void alert(@NotNull String template,@NotNull String detail){
            events.add("alert:"+template+"|"+detail);
        }

        @Override
        public @NotNull String raw(@NotNull String key){
            return "["+key+"]";
        }
    }

    private static Map<String,Object> rule(Object... kv){
        final Map<String,Object> map=new LinkedHashMap<>();
        for(int i=0;i<kv.length;i+=2)map.put((String)kv[i],kv[i+1]);
        return map;
    }

    private static Map<String,Object> config(List<Map<String,Object>> rules){
        final Map<String,Object> c=new LinkedHashMap<>();
        c.put("rules",rules);
        c.put("blacklist",new LinkedHashMap<>(Map.of("enabled",true)));
        c.put("risk",new LinkedHashMap<>(Map.of("enabled",true,"threshold",10,"verdict","suspect")));
        return c;
    }

    private static RuleContext ctx(String brand,Set<String> ns,List<String> mods){
        return new RuleContext(brand,false,ns,mods,null);
    }

    private final UUID id=UUID.randomUUID();

    @BeforeEach
    void reset(){
        RuleEngine.clear(id);
        VerdictStore.clear(id);
        Signatures.set(Signatures.Data.EMPTY);
    }

    @AfterEach
    void cleanup(){
        Signatures.set(Signatures.Data.EMPTY);
    }

    //OBSERVATION

    @Test
    void observingRuleAlertsWithoutPunishmentOrVerdict(){
        Platform.set(new TestPlatform(config(List.of(rule("name","new-rule","brand",List.of("meteor"),"verdict","cheat","punish",true,"observe",true)))));
        final List<RuleEngine.Match> m=RuleEngine.evaluate(id,Platform.get().settings().rules,ctx("meteor",Set.of(),List.of()),RuleEngine.Phase.JOIN);
        final RecordingSink sink=new RecordingSink();
        Detections.apply(id,"Bob",m,sink);
        assertEquals(1,sink.events.size(),sink.events.toString());
        assertTrue(sink.events.get(0).startsWith("alert:[alert-observe]"),sink.events.toString());
        assertEquals("observe",Detections.recent(1).get(0).outcome());
    }

    @Test
    void observeUntilDateStopsObservingAfterTheDate(){
        final Rule past=Rule.parse(rule("name","a","brand",List.of("x"),"observe-until",LocalDate.now().minusDays(1).toString()));
        final Rule future=Rule.parse(rule("name","b","brand",List.of("x"),"observe-until",LocalDate.now().toString()));
        assertNotNull(past);
        assertNotNull(future);
        assertFalse(past.observing());
        assertTrue(future.observing(),"le jour même compte encore");
        assertNull(Rule.parse(rule("name","c","brand",List.of("x"),"observe-until","demain")),"date invalide : règle ignorée");
    }

    @Test
    void punishingRuleFlagsAndPunishes(){
        Platform.set(new TestPlatform(config(List.of(rule("name","cheat","brand",List.of("meteor"),"verdict","cheat","punish",true)))));
        final RecordingSink sink=new RecordingSink();
        Detections.apply(id,"Bob",RuleEngine.evaluate(id,Platform.get().settings().rules,ctx("meteor",Set.of(),List.of()),RuleEngine.Phase.JOIN),sink);
        assertEquals(List.of("flag:CHEAT","punish:meteor"),sink.events);
    }

    //SCORE

    @Test
    void riskScoreFlagsOnceWhenThresholdIsCrossed(){
        Platform.set(new TestPlatform(config(List.of(
                rule("name","a","brand",List.of("odd"),"verdict","clean","alert",false,"score",6),
                rule("name","b","channels-any",List.of("weird*"),"verdict","clean","alert",false,"score",6),
                rule("name","c","mods",List.of("weird"),"verdict","clean","alert",false,"score",6)))));
        final List<Rule> rules=Platform.get().settings().rules;
        final RecordingSink sink=new RecordingSink();
        final RuleContext c=ctx("odd",Set.of("weirdmod"),List.of("weirdmod"));
        Detections.apply(id,"Bob",RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.JOIN),sink);
        assertTrue(sink.events.isEmpty(),"6 points : sous le seuil");
        Detections.apply(id,"Bob",RuleEngine.evaluate(id,rules,c,RuleEngine.Phase.MODS),sink);
        assertEquals(18,RuleEngine.score(id));
        assertEquals(1,sink.events.stream().filter(e->e.equals("flag:SUSPECT")).count(),"un seul passage de seuil : "+sink.events);
        assertTrue(sink.events.stream().anyMatch(e->e.startsWith("alert:[alert-risk]")),sink.events.toString());
    }

    @Test
    void observingRulesDoNotScore(){
        Platform.set(new TestPlatform(config(List.of(rule("name","a","brand",List.of("odd"),"verdict","clean","score",50,"observe",true)))));
        Detections.apply(id,"Bob",RuleEngine.evaluate(id,Platform.get().settings().rules,ctx("odd",Set.of(),List.of()),RuleEngine.Phase.JOIN),new RecordingSink());
        assertEquals(0,RuleEngine.score(id));
    }

    //SIGNATURES

    @Test
    void signaturesParseAndRejectDangerousKeywords(){
        final Signatures.Data d=Signatures.parse("""
                # test
                version: 4
                [brands]
                rusherhack
                lunar
                fab
                xx
                Vanilla-Plus
                [mods]
                boze
                <script>
                [probe-keys]
                key.boze.open=Boze
                keybind:key.freecam=Freecam
                bad key=Nope
                """);
        assertNotNull(d);
        assertEquals(4,d.version());
        assertEquals(List.of("rusherhack"),d.brands(),"lunar, fab (dans fabric), xx (trop court), vanilla refusés");
        assertEquals(List.of("boze"),d.mods());
        assertEquals(Map.of("key.boze.open","Boze","keybind:key.freecam","Freecam"),d.probeKeys());
        assertNull(Signatures.parse("[brands]\nfoo"),"sans version : fichier refusé");
    }

    @Test
    void repoSignatureFileIsValid()throws Exception{
        final Signatures.Data d=Signatures.parse(Files.readString(Path.of("../signatures.txt"),StandardCharsets.UTF_8));
        assertNotNull(d);
        assertFalse(d.brands().isEmpty());
        assertFalse(d.mods().isEmpty());
    }

    @Test
    void remoteTokenAddsDownloadedKeywordsOnly(){
        final Rule brands=Rule.parse(rule("name","cheat","brand",List.of("meteor","@remote")));
        final Rule onlyRemote=Rule.parse(rule("name","r","brand",List.of("@remote")));
        final Rule mods=Rule.parse(rule("name","m","mods",List.of("@remote")));
        assertNotNull(brands);
        assertNotNull(onlyRemote);
        assertNotNull(mods);
        assertNull(onlyRemote.match(ctx("vanilla",Set.of(),List.of())),"signatures vides : ne correspond à personne");
        assertNull(mods.match(ctx("vanilla",Set.of(),List.of("fabric"))));
        assertTrue(mods.needsMods());
        Signatures.set(new Signatures.Data(1,List.of("rusherhack"),List.of("boze"),Map.of()));
        assertNotNull(brands.match(ctx("RusherHack/1.0",Set.of(),List.of())));
        assertNotNull(brands.match(ctx("meteor-client",Set.of(),List.of())));
        assertNull(brands.match(ctx("fabric",Set.of(),List.of())));
        assertEquals("boze",mods.match(ctx("fabric",Set.of("boze"),List.of("boze"))));
    }

    //WHY

    @Test
    void whyListsFiredAndPendingRules(){
        Platform.set(new TestPlatform(config(List.of(
                rule("name","fake-vanilla","brand",List.of("regex:^vanilla$"),"channels-any",List.of("*"),"reason","Fake","score",5),
                rule("name","later","brand",List.of("vanilla"),"reason","Later")))));
        final List<Rule> rules=Platform.get().settings().rules;
        final RuleContext c=ctx("vanilla",Set.of("fabric"),List.of("fabric"));
        Detections.apply(id,"Bob",RuleEngine.evaluate(id,List.of(rules.get(0)),c,RuleEngine.Phase.MODS),new RecordingSink());
        final HistoryViews.Messages m=new HistoryViews.Messages(){
            @Override
            public @NotNull String raw(@NotNull String key){
                return key.equals("why-rule-line")?"{why-rule-line}%flags%":"{"+key+"}";
            }

            @Override
            public @NotNull List<String> rawList(@NotNull String key){
                return List.of();
            }
        };
        final List<HistoryViews.Line> lines=WhyView.why(m,id,"Bob",c);
        final String all=lines.stream().map(l->l.raw()+Arrays.toString(l.placeholders())).reduce("",(a,b)->a+"\n"+b);
        assertTrue(all.contains("fake-vanilla"),all);
        assertTrue(all.contains("{why-flag-score}"),all);
        assertTrue(all.contains("{why-pending-header}"),"règle 'later' pas encore déclenchée : "+all);
        assertTrue(all.contains("%score%, 5"),all);
    }

    //RÉSUMÉ DISCORD

    @Test
    void summaryDueTimes(){
        final Map<String,Object> c=config(List.of());
        c.put("webhooks",new LinkedHashMap<>(Map.of("summary",new LinkedHashMap<>(Map.of("enabled",true,"hour",9,"interval","daily")))));
        final TestPlatform p=new TestPlatform(c);
        final ZoneId zone=ZoneId.systemDefault();
        final long eightAm=LocalDate.of(2026,3,10).atTime(8,0).atZone(zone).toInstant().toEpochMilli();
        final long tenAm=LocalDate.of(2026,3,10).atTime(10,0).atZone(zone).toInstant().toEpochMilli();
        final long nineSameDay=LocalDate.of(2026,3,10).atTime(9,0).atZone(zone).toInstant().toEpochMilli();
        final long nineNextDay=LocalDate.of(2026,3,11).atTime(9,0).atZone(zone).toInstant().toEpochMilli();
        assertEquals(nineSameDay,DiscordSummary.nextDue(eightAm,p.settings));
        assertEquals(nineNextDay,DiscordSummary.nextDue(tenAm,p.settings));
        c.put("webhooks",new LinkedHashMap<>(Map.of("summary",new LinkedHashMap<>(Map.of("enabled",true,"hour",9,"interval","weekly")))));
        final TestPlatform weekly=new TestPlatform(c);
        assertEquals(LocalDate.of(2026,3,17).atTime(9,0).atZone(zone).toInstant().toEpochMilli(),DiscordSummary.nextDue(tenAm,weekly.settings));
    }

    //TABLEAU DE BORD

    @Test
    void dashboardEscapesPlayerText(){
        assertEquals("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;",Dashboard.esc("<script>alert('x')</script> & \""));
    }

    //NETTOYAGE

    @Test
    void retainForgetsOfflinePlayers(){
        RuleEngine.addScore(id,3);
        VerdictStore.flag(id,VerdictStore.Level.SUSPECT,"x");
        final UUID other=UUID.randomUUID();
        RuleEngine.addScore(other,1);
        RuleEngine.retain(Set.of(other));
        VerdictStore.retain(Set.of(other));
        assertEquals(0,RuleEngine.score(id));
        assertEquals(VerdictStore.Level.CLEAN,VerdictStore.get(id));
        assertEquals(1,RuleEngine.score(other));
        RuleEngine.clear(other);
    }

    @Test
    void channelNamespaceRejectsForgedNames(){
        assertEquals("fabric",Sanitize.channelNamespace("fabric:registry/sync"));
        assertEquals("wdl",Sanitize.channelNamespace("WDL|INIT"));
        assertEquals("bungeecord",Sanitize.channelNamespace("BungeeCord"));
        assertNull(Sanitize.channelNamespace(""));
        assertNull(Sanitize.channelNamespace("''"));
        assertNull(Sanitize.channelNamespace(":x"));
        assertNull(Sanitize.channelNamespace("a b:c"));
        assertNull(Sanitize.channelNamespace("x".repeat(200)));
    }

    @Test
    void parseDurationUnits(){
        assertEquals(30_000L,HistoryViews.parseDuration("30s"));
        assertEquals(31_536_000_000L,HistoryViews.parseDuration("1y"));
        assertEquals(-1,HistoryViews.parseDuration("0d"));
        assertEquals(-1,HistoryViews.parseDuration("5x"));
    }
}
