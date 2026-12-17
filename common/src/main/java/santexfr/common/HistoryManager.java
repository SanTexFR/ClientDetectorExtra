package santexfr.common;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import santexfr.api.HistoryEntry;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantLock;

/** Historique des clients en SQLite ou MySQL. Toutes les méthodes sont bloquantes : à appeler en async. */
public class HistoryManager{
    private final Platform plugin;
    private static final int BATCH_SIZE=50;
    /** Passe à true à la fermeture : les tâches encore en cours ne rouvrent plus de connexion. */
    private volatile boolean closed;
    private Connection connection;
    private HikariDataSource pool;
    private final ReentrantLock sqliteLock=new ReentrantLock();
    private final ConcurrentLinkedQueue<Object[]> pending=new ConcurrentLinkedQueue<>();
    private final Map<UUID,String> lastBrand=new ConcurrentHashMap<>();
    private boolean mysql;
    private String url,user,password;

    public HistoryManager(@NotNull Platform plugin){
        this.plugin=plugin;
    }

    public boolean init(){
        try{
            final Settings cfg=plugin.settings();
            mysql=cfg.historyMysql;
            if(mysql){
                //Velocity et Fabric embarquent le driver : le charger l'enregistre auprès de DriverManager
                try{
                    Class.forName("com.mysql.cj.jdbc.Driver");
                }catch(ClassNotFoundException ignored){}
                url="jdbc:mysql://"+cfg.mysqlHost+":"+cfg.mysqlPort+"/"+cfg.mysqlDatabase
                        +"?useSSL="+cfg.mysqlSsl+"&autoReconnect=true&characterEncoding=UTF-8";
                user=cfg.mysqlUsername;
                password=cfg.mysqlPassword;
                final HikariConfig hc=new HikariConfig();
                hc.setJdbcUrl(url);
                hc.setUsername(user);
                hc.setPassword(password);
                hc.setPoolName("ClientDetectorExtra");
                hc.setMaximumPoolSize(cfg.mysqlPoolSize);
                hc.setMinimumIdle(1);
                hc.setConnectionTimeout(5000);
                pool=new HikariDataSource(hc);
            }else{
                Class.forName("org.sqlite.JDBC");
                plugin.dataFolder().mkdirs();
                url="jdbc:sqlite:"+new File(plugin.dataFolder(),"history.db").getAbsolutePath();
            }
            try(Handle h=open();Statement st=h.c.createStatement()){
                if(mysql){
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS cde_history (uuid VARCHAR(36) NOT NULL, name VARCHAR(32) NOT NULL, brand VARCHAR(255) NOT NULL, bedrock TINYINT NOT NULL, time BIGINT NOT NULL, INDEX idx_uuid (uuid), INDEX idx_name (name), INDEX idx_time (time)) DEFAULT CHARSET=utf8mb4");
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS cde_violations (uuid VARCHAR(36) NOT NULL, reason VARCHAR(255) NOT NULL, time BIGINT NOT NULL, INDEX idx_v_uuid (uuid)) DEFAULT CHARSET=utf8mb4");
                    //Anciennes tables (1.4.0) : pseudo limité à 16 caractères, trop court pour les joueurs Bedrock préfixés
                    try{
                        st.executeUpdate("ALTER TABLE cde_history MODIFY name VARCHAR(32) NOT NULL");
                    }catch(SQLException ignored){}
                }else{
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS history (uuid TEXT NOT NULL, name TEXT NOT NULL, brand TEXT NOT NULL, bedrock INTEGER NOT NULL, time INTEGER NOT NULL)");
                    st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_history_uuid ON history(uuid)");
                    st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_history_name ON history(name)");
                    st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_history_time ON history(time)");
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS violations (uuid TEXT NOT NULL, reason TEXT NOT NULL, time INTEGER NOT NULL)");
                    st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_violations_uuid ON violations(uuid)");
                }
            }
            loadKnownClients();
            plugin.logger().info("Historique connecté ("+(mysql?"MySQL":"SQLite")+").");
            return true;
        }catch(Exception e){
            //Ne pas laisser un pool ouvert (et ses threads) à chaque reload avec une base inaccessible
            if(pool!=null){
                pool.close();
                pool=null;
            }
            plugin.logger().warning("Impossible d'initialiser l'historique : "+e.getMessage());
            return false;
        }
    }

    private @NotNull String table(){
        return mysql?"cde_history":"history";
    }

    /** Connexion empruntée : rendue au pool (MySQL) ou libère le verrou (SQLite, connexion unique) à la fermeture. */
    private final class Handle implements AutoCloseable{
        final Connection c;

        Handle()throws SQLException{
            if(closed)throw new SQLException("historique fermé (rechargement en cours)");
            if(mysql){
                c=pool.getConnection();
            }else{
                sqliteLock.lock();
                try{
                    if(connection==null||connection.isClosed())connection=DriverManager.getConnection(url);
                    c=connection;
                }catch(SQLException e){
                    sqliteLock.unlock();
                    throw e;
                }
            }
        }

        @Override
        public void close()throws SQLException{
            if(mysql)c.close();
            else sqliteLock.unlock();
        }
    }

    private @NotNull Handle open()throws SQLException{
        return new Handle();
    }

    /** Écrit les connexions en attente en une seule requête groupée. */
    public void flush(){
        if(pending.isEmpty())return;
        final List<Object[]> batch=new ArrayList<>();
        Object[] row;
        while((row=pending.poll())!=null)batch.add(row);
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("INSERT INTO "+table()+"(uuid,name,brand,bedrock,time) VALUES(?,?,?,?,?)")){
            for(final Object[] r:batch){
                ps.setString(1,(String)r[0]);
                ps.setString(2,(String)r[1]);
                ps.setString(3,(String)r[2]);
                ps.setInt(4,(Integer)r[3]);
                ps.setLong(5,(Long)r[4]);
                ps.addBatch();
            }
            ps.executeBatch();
            plugin.debug("Historique : "+batch.size()+" connexion(s) écrite(s).");
        }catch(SQLException e){
            //Une ligne invalide ne doit pas faire perdre tout le lot : on réessaie ligne par ligne
            plugin.logger().warning("Erreur historique (flush), nouvel essai ligne par ligne : "+e.getMessage());
            for(final Object[] r:batch){
                try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("INSERT INTO "+table()+"(uuid,name,brand,bedrock,time) VALUES(?,?,?,?,?)")){
                    ps.setString(1,(String)r[0]);
                    ps.setString(2,(String)r[1]);
                    ps.setString(3,(String)r[2]);
                    ps.setInt(4,(Integer)r[3]);
                    ps.setLong(5,(Long)r[4]);
                    ps.executeUpdate();
                }catch(SQLException ignored){}
            }
        }
    }

    /**
     * Met une connexion en file (écrite par lots) et renvoie le client de la connexion précédente (ou null).
     * Le dernier client de chaque joueur est gardé en mémoire pour éviter une requête à chaque connexion.
     */
    public @Nullable String record(@NotNull UUID uuid,@NotNull String name,@NotNull String brand,boolean bedrock){
        String previous=lastBrand.get(uuid);
        if(previous==null){
            try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT brand FROM "+table()+" WHERE uuid=? ORDER BY time DESC LIMIT 1")){
                ps.setString(1,uuid.toString());
                try(ResultSet rs=ps.executeQuery()){
                    if(rs.next())previous=rs.getString(1);
                }
            }catch(SQLException e){
                plugin.logger().warning("Erreur historique (record) : "+e.getMessage());
            }
        }
        final String clean=Sanitize.brand(brand);
        final String stored=clean.length()>255?clean.substring(0,255):clean;
        lastBrand.put(uuid,stored);
        final String storedName=name.length()>32?name.substring(0,32):name;
        pending.add(new Object[]{uuid.toString(),storedName.toLowerCase(),stored,bedrock?1:0,System.currentTimeMillis()});
        if(pending.size()>=BATCH_SIZE)flush();
        return previous;
    }

    public @NotNull List<HistoryEntry> getHistory(@NotNull String name,int limit){
        flush();
        final List<HistoryEntry> list=new ArrayList<>();
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT brand,bedrock,time FROM "+table()+" WHERE name=? ORDER BY time DESC LIMIT ?")){
            ps.setString(1,name.toLowerCase());
            ps.setInt(2,limit);
            try(ResultSet rs=ps.executeQuery()){
                while(rs.next())list.add(new HistoryEntry(rs.getString(1),rs.getInt(2)==1,rs.getLong(3)));
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (history) : "+e.getMessage());
        }
        return list;
    }

    /** Nombre de joueurs uniques par client depuis une date (millisecondes). */
    public @NotNull Map<String,Integer> getStatsSince(long since){
        flush();
        final Map<String,Integer> map=new LinkedHashMap<>();
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT brand,COUNT(DISTINCT uuid) FROM "+table()+" WHERE time>=? GROUP BY brand")){
            ps.setLong(1,since);
            try(ResultSet rs=ps.executeQuery()){
                while(rs.next())map.put(rs.getString(1),rs.getInt(2));
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (stats) : "+e.getMessage());
        }
        return map;
    }

    /** Nombre de joueurs uniques depuis une date (millisecondes). */
    public int getUniquePlayersSince(long since){
        flush();
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT COUNT(DISTINCT uuid) FROM "+table()+" WHERE time>=?")){
            ps.setLong(1,since);
            try(ResultSet rs=ps.executeQuery()){
                if(rs.next())return rs.getInt(1);
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (stats) : "+e.getMessage());
        }
        return 0;
    }

    private @NotNull String violationsTable(){
        return mysql?"cde_violations":"violations";
    }

    /** Résumé d'un joueur pour /cdetect lookup. */
    public record Lookup(int joins,long firstSeen,long lastSeen,@NotNull String lastBrand,boolean lastBedrock,@NotNull Map<String,Integer> brands,int violations){}

    /** Supprime l'historique (et les infractions) plus ancien qu'une date. Renvoie le nombre de lignes supprimées. */
    public int purge(long before){
        int removed=0;
        flush();
        try(Handle h=open()){
            for(final String t:new String[]{table(),violationsTable()}){
                try(PreparedStatement ps=h.c.prepareStatement("DELETE FROM "+t+" WHERE time<?")){
                    ps.setLong(1,before);
                    removed+=ps.executeUpdate();
                }
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (purge) : "+e.getMessage());
        }
        return removed;
    }

    /** Enregistre une infraction et renvoie le nombre d'infractions du joueur depuis "since" (celle-ci comprise). */
    public int addViolation(@NotNull UUID uuid,@NotNull String reason,long since){
        flush();
        try(Handle h=open()){
            final Connection con=h.c;
            try(PreparedStatement ps=con.prepareStatement("INSERT INTO "+violationsTable()+"(uuid,reason,time) VALUES(?,?,?)")){
                ps.setString(1,uuid.toString());
                ps.setString(2,reason.length()>255?reason.substring(0,255):reason);
                ps.setLong(3,System.currentTimeMillis());
                ps.executeUpdate();
            }
            try(PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM "+violationsTable()+" WHERE uuid=? AND time>=?")){
                ps.setString(1,uuid.toString());
                ps.setLong(2,since);
                try(ResultSet rs=ps.executeQuery()){
                    if(rs.next())return rs.getInt(1);
                }
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (violation) : "+e.getMessage());
        }
        return 1;
    }

    public @Nullable Lookup lookup(@NotNull String name){
        flush();
        try(Handle h=open()){
            final Connection con=h.c;
            String uuid=null;
            int joins=0;
            long first=0,last=0;
            String lastBrand="";
            boolean lastBedrock=false;
            final Map<String,Integer> brands=new LinkedHashMap<>();
            try(PreparedStatement ps=con.prepareStatement("SELECT uuid,brand,bedrock,time FROM "+table()+" WHERE name=? ORDER BY time DESC")){
                ps.setString(1,name.toLowerCase());
                try(ResultSet rs=ps.executeQuery()){
                    while(rs.next()){
                        if(joins==0){
                            uuid=rs.getString(1);
                            lastBrand=rs.getString(2);
                            lastBedrock=rs.getInt(3)==1;
                            last=rs.getLong(4);
                        }
                        joins++;
                        first=rs.getLong(4);
                        brands.merge(rs.getString(2),1,Integer::sum);
                    }
                }
            }
            if(joins==0)return null;
            int violations=0;
            try(PreparedStatement ps=con.prepareStatement("SELECT COUNT(*) FROM "+violationsTable()+" WHERE uuid=?")){
                ps.setString(1,uuid);
                try(ResultSet rs=ps.executeQuery()){
                    if(rs.next())violations=rs.getInt(1);
                }
            }
            return new Lookup(joins,first,last,lastBrand,lastBedrock,brands,violations);
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (lookup) : "+e.getMessage());
            return null;
        }
    }

    /** Écrit l'historique depuis "since" au format CSV. Renvoie le nombre de lignes écrites. */
    public int exportCsv(long since,@NotNull Writer out)throws IOException{
        flush();
        int count=0;
        out.write("uuid,name,brand,bedrock,date\n");
        final SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT uuid,name,brand,bedrock,time FROM "+table()+" WHERE time>=? ORDER BY time DESC")){
            ps.setLong(1,since);
            try(ResultSet rs=ps.executeQuery()){
                while(rs.next()){
                    out.write(rs.getString(1)+","+rs.getString(2)+","+csv(rs.getString(3))+","+(rs.getInt(4)==1)+","+fmt.format(new Date(rs.getLong(5)))+"\n");
                    count++;
                }
            }
        }catch(SQLException e){
            throw new IOException(e.getMessage(),e);
        }
        return count;
    }

    static @NotNull String csv(@NotNull String value){
        if(value.contains(",")||value.contains("\"")||value.contains("\n"))return "\""+value.replace("\"","\"\"")+"\"";
        return value;
    }

    /** Clients (noms de base) déjà vus sur le serveur, pour l'alerte "client jamais vu". */
    private final Set<String> knownClients=ConcurrentHashMap.newKeySet();
    /** Base vide au démarrage : on apprend sans alerter, sinon tous les clients seraient "nouveaux". */
    private boolean learning;

    private void loadKnownClients(){
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT DISTINCT brand FROM "+table())){
            try(ResultSet rs=ps.executeQuery()){
                while(rs.next())knownClients.add(plugin.baseBrand(rs.getString(1)).toLowerCase());
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (clients connus) : "+e.getMessage());
        }
        learning=knownClients.isEmpty();
    }

    /** true la première fois qu'un client (nom de base) apparaît sur le serveur. */
    public boolean isNewClient(@NotNull String baseBrand){
        final boolean added=knownClients.add(baseBrand.toLowerCase());
        if(learning&&knownClients.size()>=3){
            //Base vide au démarrage : après quelques clients appris, les alertes reprennent sans attendre un redémarrage
            learning=false;
            return false;
        }
        return added&&!learning;
    }

    /** UUID d'un joueur d'après son pseudo (dernière connexion connue), ou null. */
    public @Nullable String findUuid(@NotNull String name){
        flush();
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT uuid FROM "+table()+" WHERE name=? ORDER BY time DESC LIMIT 1")){
            ps.setString(1,name.toLowerCase());
            try(ResultSet rs=ps.executeQuery()){
                if(rs.next())return rs.getString(1);
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (uuid) : "+e.getMessage());
        }
        return null;
    }

    /** Infraction enregistrée : raison et date. */
    public record Strike(@NotNull String reason,long time){}

    /** Infractions d'un joueur, de la plus récente à la plus ancienne. */
    public @NotNull List<Strike> getStrikes(@NotNull String uuid,int limit){
        final List<Strike> list=new ArrayList<>();
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT reason,time FROM "+violationsTable()+" WHERE uuid=? ORDER BY time DESC LIMIT ?")){
            ps.setString(1,uuid);
            ps.setInt(2,limit);
            try(ResultSet rs=ps.executeQuery()){
                while(rs.next())list.add(new Strike(rs.getString(1),rs.getLong(2)));
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (strikes) : "+e.getMessage());
        }
        return list;
    }

    public int countStrikes(@NotNull String uuid){
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("SELECT COUNT(*) FROM "+violationsTable()+" WHERE uuid=?")){
            ps.setString(1,uuid);
            try(ResultSet rs=ps.executeQuery()){
                if(rs.next())return rs.getInt(1);
            }
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (strikes) : "+e.getMessage());
        }
        return 0;
    }

    /** Supprime toutes les infractions d'un joueur. Renvoie le nombre supprimé. */
    public int resetStrikes(@NotNull String uuid){
        try(Handle h=open();PreparedStatement ps=h.c.prepareStatement("DELETE FROM "+violationsTable()+" WHERE uuid=?")){
            ps.setString(1,uuid);
            return ps.executeUpdate();
        }catch(SQLException e){
            plugin.logger().warning("Erreur historique (reset strikes) : "+e.getMessage());
            return 0;
        }
    }

    public void close(){
        flush();
        closed=true;
        if(pool!=null)pool.close();
        sqliteLock.lock();
        try{
            if(connection!=null)connection.close();
        }catch(SQLException ignored){
        }finally{
            sqliteLock.unlock();
        }
    }
}
