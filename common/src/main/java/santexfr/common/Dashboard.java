package santexfr.common;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.api.HistoryEntry;
import santexfr.common.rules.RuleEngine;

import javax.net.ssl.SSLContext;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tableau de bord web en lecture seule : joueurs connectés (client, verdict, score), dernières détections,
 * répartition des clients et fiche d'un joueur depuis l'historique.
 * <p>
 * Accès protégé par un jeton (config ou dashboard-token.txt) ; écoute sur 127.0.0.1 par défaut. Pour l'ouvrir
 * à l'extérieur, passer par un proxy HTTPS plutôt que d'exposer le port.
 */
public final class Dashboard{
    private static final String COOKIE="cde_token";
    private static final int MAX_FAILS_PER_MINUTE=10;

    private static HttpServer server;
    private static ExecutorService executor;
    private static volatile String token="";
    private static volatile boolean secure;
    private static final Map<String,int[]> fails=new ConcurrentHashMap<>();
    private static volatile long failsWindow;

    private Dashboard(){}

    static synchronized void start(@NotNull Settings st){
        stop();
        if(!st.dashboardEnabled)return;
        final Platform platform=Platform.get();
        token=st.dashboardToken.isEmpty()?loadOrCreateToken():st.dashboardToken;
        if(token.length()<16)platform.logger().warning("dashboard.token est court : utilise au moins 16 caractères.");
        try{
            final InetSocketAddress address=new InetSocketAddress(st.dashboardBind,st.dashboardPort);
            if(st.dashboardTls){
                final SSLContext ssl=DashboardTls.context(st);
                if(ssl==null)return;
                final HttpsServer https=HttpsServer.create(address,0);
                https.setHttpsConfigurator(new HttpsConfigurator(ssl));
                server=https;
            }else{
                server=HttpServer.create(address,0);
            }
        }catch(IOException|RuntimeException e){
            platform.logger().warning("Tableau de bord : impossible d'écouter sur "+st.dashboardBind+":"+st.dashboardPort+" ("+e.getMessage()+")");
            return;
        }catch(NoClassDefFoundError e){
            platform.logger().warning("Tableau de bord indisponible : ce Java n'a pas le module jdk.httpserver.");
            return;
        }
        executor=Executors.newFixedThreadPool(2,r->{
            final Thread t=new Thread(r,"ClientDetectorExtra-Dashboard");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(executor);
        server.createContext("/",Dashboard::handle);
        server.start();
        secure=st.dashboardTls;
        platform.logger().info("Tableau de bord : "+(secure?"https":"http")+"://"+st.dashboardBind+":"+st.dashboardPort+"/ (jeton dans "
                +(st.dashboardToken.isEmpty()?"dashboard-token.txt":"config")+")");
        if(!secure&&!st.dashboardBind.equals("127.0.0.1")&&!st.dashboardBind.equals("localhost"))
            platform.logger().warning("Tableau de bord accessible depuis le réseau, en HTTP non chiffré : préfère un proxy HTTPS.");
    }

    static synchronized void stop(){
        if(server!=null){
            server.stop(0);
            server=null;
        }
        if(executor!=null){
            executor.shutdownNow();
            executor=null;
        }
    }

    private static @NotNull String loadOrCreateToken(){
        final File file=new File(Platform.get().dataFolder(),"dashboard-token.txt");
        try{
            if(file.isFile()){
                final String t=Files.readString(file.toPath(),StandardCharsets.UTF_8).trim();
                if(t.length()>=16)return t;
            }
            final byte[] bytes=new byte[24];
            new SecureRandom().nextBytes(bytes);
            final String t=HexFormat.of().formatHex(bytes);
            Files.writeString(file.toPath(),t,StandardCharsets.UTF_8);
            return t;
        }catch(IOException e){
            Platform.get().logger().warning("dashboard-token.txt : "+e.getMessage());
            return UUID.randomUUID().toString()+UUID.randomUUID();
        }
    }

    //REQUÊTES

    private static void handle(@NotNull HttpExchange ex)throws IOException{
        try(ex){
            if(!ex.getRequestMethod().equals("GET")){
                send(ex,405,"text/plain","Method not allowed");
                return;
            }
            final Map<String,String> query=query(ex.getRequestURI().getRawQuery());
            final String ip=ex.getRemoteAddress().getAddress().getHostAddress();
            //Jeton dans l'URL : on le met en cookie et on l'enlève de l'adresse (historique du navigateur)
            final String given=query.get("token");
            if(given!=null){
                if(!checkToken(ip,given)){
                    send(ex,401,"text/html",page("Access denied","<p>Wrong token.</p>"+loginForm()));
                    return;
                }
                ex.getResponseHeaders().add("Set-Cookie",COOKIE+"="+sessionValue()+"; HttpOnly; SameSite=Strict; Path=/"+(secure?"; Secure":""));
                ex.getResponseHeaders().add("Location",ex.getRequestURI().getPath());
                send(ex,303,"text/plain","");
                return;
            }
            if(!checkCookie(cookie(ex))){
                send(ex,401,"text/html",page("Login",loginForm()));
                return;
            }
            final String path=ex.getRequestURI().getPath();
            switch(path){
                case "/"->send(ex,200,"text/html",overview(query.getOrDefault("period","1d")));
                case "/player"->send(ex,200,"text/html",player(query.getOrDefault("name","")));
                default->send(ex,404,"text/html",page("Not found","<p>Not found.</p>"));
            }
        }catch(RuntimeException e){
            Platform.get().logger().warning("Tableau de bord : "+e);
        }
    }

    /** Compare le jeton en temps constant ; trop d'échecs d'une même adresse sont refusés pendant une minute. */
    private static boolean checkToken(@NotNull String ip,@Nullable String given){
        final long minute=System.currentTimeMillis()/60_000L;
        if(minute!=failsWindow){
            fails.clear();
            failsWindow=minute;
        }
        final int[] count=fails.computeIfAbsent(ip,k->new int[1]);
        if(count[0]>=MAX_FAILS_PER_MINUTE)return false;
        final boolean ok=given!=null&&!token.isEmpty()&&MessageDigest.isEqual(
                given.getBytes(StandardCharsets.UTF_8),token.getBytes(StandardCharsets.UTF_8));
        if(!ok&&given!=null)count[0]++;
        return ok;
    }

    /** Valeur du cookie : empreinte SHA-256 du jeton (le jeton lui-même ne circule qu'une fois). */
    private static @NotNull String sessionValue(){
        try{
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("cde:"+token).getBytes(StandardCharsets.UTF_8)));
        }catch(NoSuchAlgorithmException e){
            throw new IllegalStateException(e);
        }
    }

    private static boolean checkCookie(@Nullable String value){
        return value!=null&&!token.isEmpty()&&MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),sessionValue().getBytes(StandardCharsets.UTF_8));
    }

    private static @Nullable String cookie(@NotNull HttpExchange ex){
        for(final String header:ex.getRequestHeaders().getOrDefault("Cookie",List.of())){
            for(final String part:header.split(";")){
                final String p=part.trim();
                if(p.startsWith(COOKIE+"="))return p.substring(COOKIE.length()+1);
            }
        }
        return null;
    }

    private static void send(@NotNull HttpExchange ex,int code,@NotNull String type,@NotNull String body)throws IOException{
        final byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type",type+"; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control","no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        ex.getResponseHeaders().set("X-Frame-Options","DENY");
        ex.getResponseHeaders().set("Referrer-Policy","no-referrer");
        ex.getResponseHeaders().set("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; form-action 'self'");
        ex.sendResponseHeaders(code,bytes.length==0?-1:bytes.length);
        if(bytes.length>0)try(OutputStream os=ex.getResponseBody()){
            os.write(bytes);
        }
    }

    private static @NotNull Map<String,String> query(@Nullable String raw){
        final Map<String,String> map=new HashMap<>();
        if(raw==null)return map;
        for(final String pair:raw.split("&")){
            final int eq=pair.indexOf('=');
            if(eq<=0)continue;
            try{
                map.put(URLDecoder.decode(pair.substring(0,eq),StandardCharsets.UTF_8),URLDecoder.decode(pair.substring(eq+1),StandardCharsets.UTF_8));
            }catch(IllegalArgumentException ignored){}
        }
        return map;
    }

    //PAGES

    private static @NotNull String overview(@NotNull String period){
        final Platform platform=Platform.get();
        final StringBuilder b=new StringBuilder();
        final List<Platform.PlayerInfo> online=platform.onlinePlayers();
        final Map<VerdictStore.Level,Integer> verdicts=new EnumMap<>(VerdictStore.Level.class);
        for(final Platform.PlayerInfo p:online)verdicts.merge(VerdictStore.get(p.id()),1,Integer::sum);

        b.append("<div class=cards>");
        card(b,"Online",String.valueOf(online.size()));
        for(final VerdictStore.Level l:VerdictStore.Level.values())card(b,l.name(),String.valueOf(verdicts.getOrDefault(l,0)));
        card(b,"Signatures","v"+Signatures.current().version());
        b.append("</div>");

        b.append("<h2>Online players</h2><table><tr><th>Player<th>Client<th>Bedrock<th>Server<th>Verdict<th>Score</tr>");
        for(final Platform.PlayerInfo p:online){
            final VerdictStore.Level l=VerdictStore.get(p.id());
            b.append("<tr><td><a href=\"/player?name=").append(url(p.name())).append("\">").append(esc(p.name())).append("</a><td>")
                    .append(esc(p.brand())).append("<td>").append(p.bedrock()?"yes":"no").append("<td>").append(esc(p.server()))
                    .append("<td class=").append(l.name().toLowerCase(Locale.ROOT)).append('>').append(l.name())
                    .append("<td>").append(RuleEngine.score(p.id())).append("</tr>");
        }
        if(online.isEmpty())b.append("<tr><td colspan=6 class=muted>Nobody online.</tr>");
        b.append("</table>");

        b.append("<h2>Recent detections</h2><table><tr><th>Time<th>Player<th>Rule<th>Detail<th>Outcome</tr>");
        final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM HH:mm:ss");
        final List<Detections.Entry> recent=Detections.recent(50);
        for(final Detections.Entry e:recent){
            b.append("<tr><td>").append(fmt.format(new Date(e.time()))).append("<td><a href=\"/player?name=").append(url(e.player()))
                    .append("\">").append(esc(e.player())).append("</a><td>").append(esc(e.rule())).append("<td>").append(esc(e.detail()))
                    .append("<td>").append(esc(e.outcome())).append("</tr>");
        }
        if(recent.isEmpty())b.append("<tr><td colspan=5 class=muted>No detection since the server started.</tr>");
        b.append("</table>");

        final HistoryManager history=platform.history();
        final long ms=switch(period){
            case "7d"->7*86_400_000L;
            case "30d"->30*86_400_000L;
            default->86_400_000L;
        };
        b.append("<h2>Clients <span class=muted>(unique players, ");
        for(final String p:List.of("1d","7d","30d"))
            b.append(p.equals(period)||(!List.of("7d","30d").contains(period)&&p.equals("1d"))?"<b>"+p+"</b> ":"<a href=\"/?period="+p+"\">"+p+"</a> ");
        b.append(")</span></h2>");
        if(history==null)b.append("<p class=muted>History is disabled.</p>");
        else{
            final long since=System.currentTimeMillis()-ms;
            final Map<String,Integer> clients=new HashMap<>();
            history.getStatsSince(since).forEach((brand,count)->clients.merge(platform.baseBrand(brand),count,Integer::sum));
            final int total=Math.max(1,history.getUniquePlayersSince(since));
            final List<Map.Entry<String,Integer>> list=new ArrayList<>(clients.entrySet());
            list.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
            b.append("<table>");
            for(final Map.Entry<String,Integer> e:list){
                final int pct=Math.round(e.getValue()*100f/total);
                b.append("<tr><td>").append(esc(e.getKey())).append("<td style=\"width:60%\"><div class=bar style=\"width:")
                        .append(Math.min(100,pct)).append("%\"></div><td>").append(e.getValue()).append(" (").append(pct).append("%)</tr>");
            }
            if(list.isEmpty())b.append("<tr><td class=muted>No data.</tr>");
            b.append("</table>");
        }
        b.append("<h2>Player lookup</h2><form action=\"/player\"><input name=name placeholder=\"Player name\" maxlength=32> <button>Search</button></form>");
        return page("Overview",b.toString());
    }

    private static @NotNull String player(@NotNull String name){
        final Platform platform=Platform.get();
        final String clean=name.trim();
        if(clean.isEmpty()||clean.length()>32)return page("Player","<p>Invalid name.</p>");
        final StringBuilder b=new StringBuilder("<p><a href=\"/\">&larr; Overview</a></p><h2>").append(esc(clean)).append("</h2>");

        Platform.PlayerInfo live=null;
        for(final Platform.PlayerInfo p:platform.onlinePlayers())if(p.name().equalsIgnoreCase(clean))live=p;
        if(live!=null){
            final VerdictStore.Level l=VerdictStore.get(live.id());
            b.append("<p>Online on <b>").append(esc(live.server())).append("</b> with <b>").append(esc(live.brand()))
                    .append("</b> &middot; verdict <span class=").append(l.name().toLowerCase(Locale.ROOT)).append('>').append(l.name())
                    .append("</span> &middot; score ").append(RuleEngine.score(live.id())).append("</p>");
            final List<String> reasons=VerdictStore.reasons(live.id());
            if(!reasons.isEmpty())b.append("<p class=muted>").append(esc(String.join(", ",reasons))).append("</p>");
            b.append("<table><tr><th>Rule<th>Reason<th>Detail</tr>");
            for(final RuleEngine.Match m:RuleEngine.fired(live.id()))
                b.append("<tr><td>").append(esc(m.rule().name)).append("<td>").append(esc(m.rule().reason)).append("<td>").append(esc(m.detail())).append("</tr>");
            b.append("</table>");
        }else{
            b.append("<p class=muted>Offline.</p>");
        }

        final HistoryManager history=platform.history();
        if(history==null)return page(clean,b.append("<p class=muted>History is disabled.</p>").toString());
        final HistoryManager.Lookup l=history.lookup(clean);
        if(l==null)return page(clean,b.append("<p class=muted>Never seen.</p>").toString());
        final SimpleDateFormat fmt=new SimpleDateFormat("dd/MM/yyyy HH:mm");
        b.append("<div class=cards>");
        card(b,"Joins",String.valueOf(l.joins()));
        card(b,"First seen",fmt.format(new Date(l.firstSeen())));
        card(b,"Last seen",fmt.format(new Date(l.lastSeen())));
        card(b,"Strikes",String.valueOf(l.violations()));
        b.append("</div><h2>Clients used</h2><table>");
        final List<Map.Entry<String,Integer>> brands=new ArrayList<>(l.brands().entrySet());
        brands.sort(Map.Entry.<String,Integer>comparingByValue().reversed());
        for(final Map.Entry<String,Integer> e:brands)
            b.append("<tr><td>").append(esc(e.getKey())).append("<td>").append(e.getValue()).append("</tr>");
        b.append("</table><h2>Last connections</h2><table><tr><th>Date<th>Client<th>Bedrock</tr>");
        for(final HistoryEntry e:history.getHistory(clean,30))
            b.append("<tr><td>").append(fmt.format(new Date(e.time()))).append("<td>").append(esc(e.brand()))
                    .append("<td>").append(e.bedrock()?"yes":"no").append("</tr>");
        b.append("</table>");
        return page(clean,b.toString());
    }

    private static void card(@NotNull StringBuilder b,@NotNull String label,@NotNull String value){
        b.append("<div class=card><div class=muted>").append(esc(label)).append("</div><div class=big>").append(esc(value)).append("</div></div>");
    }

    private static @NotNull String loginForm(){
        return "<form action=\"/\"><input type=password name=token placeholder=\"Token\" autocomplete=off> <button>Open</button></form>";
    }

    private static @NotNull String page(@NotNull String title,@NotNull String body){
        return "<!DOCTYPE html><html><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\"><title>"
                +esc(title)+" - ClientDetectorExtra</title><style>"
                +"body{font-family:system-ui,sans-serif;background:#16181d;color:#e6e6e6;margin:0 auto;max-width:1100px;padding:24px}"
                +"a{color:#6cc4ff}h1{font-size:20px}h2{font-size:16px;margin-top:28px}table{width:100%;border-collapse:collapse}"
                +"th,td{text-align:left;padding:6px 8px;border-bottom:1px solid #2a2d35;font-size:14px}th{color:#9aa0aa;font-weight:600}"
                +".muted{color:#8a8f99}.cards{display:flex;flex-wrap:wrap;gap:12px}.card{background:#1f2229;border-radius:8px;padding:12px 16px;min-width:110px}"
                +".big{font-size:22px;font-weight:600}.bar{height:10px;background:#5b8def;border-radius:5px}"
                +".clean{color:#5fd38d}.protected{color:#e8d44d}.suspect{color:#f0a03c}.cheat{color:#ff5c5c}"
                +"input,button{background:#1f2229;color:#e6e6e6;border:1px solid #3a3e48;border-radius:6px;padding:6px 10px}"
                +"</style></head><body><h1>ClientDetectorExtra</h1>"+body+"</body></html>";
    }

    /** Échappe un texte (souvent fourni par un joueur : brand, pseudo) avant de l'insérer dans la page. */
    static @NotNull String esc(@NotNull String s){
        final StringBuilder sb=new StringBuilder(s.length());
        for(final char c:s.toCharArray()){
            switch(c){
                case '<'->sb.append("&lt;");
                case '>'->sb.append("&gt;");
                case '&'->sb.append("&amp;");
                case '"'->sb.append("&quot;");
                case '\''->sb.append("&#39;");
                default->sb.append(c);
            }
        }
        return sb.toString();
    }

    private static @NotNull String url(@NotNull String s){
        return URLEncoder.encode(s,StandardCharsets.UTF_8);
    }
}
