package com.harshit.monitoring.service;

import com.harshit.monitoring.config.RateLimitConfig;
import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PolicyService {
    public record PolicyView(String path, int maxRequests, int windowSeconds, String updatedBy, LocalDateTime updatedAt) {}
    public record AuditView(long id, String path, String action, Integer oldMaxRequests, Integer oldWindowSeconds,
                            Integer newMaxRequests, Integer newWindowSeconds, String changedBy, LocalDateTime changedAt) {}
    private final JdbcTemplate jdbc;
    private final RateLimitConfig config;
    private final Map<String, PolicyView> active = new ConcurrentHashMap<>();
    public PolicyService(JdbcTemplate jdbc, RateLimitConfig config) { this.jdbc=jdbc; this.config=config; }
    @PostConstruct public void load() {
        for (PolicyView value : jdbc.query("SELECT path,max_requests,window_seconds,updated_by,updated_at FROM rate_limit_policies",
                (rs,n) -> new PolicyView(rs.getString(1),rs.getInt(2),rs.getInt(3),rs.getString(4),rs.getTimestamp(5).toLocalDateTime()))) {
            active.put(value.path(),value);
        }
    }
    public RateLimitConfig.Policy resolve(String path) {
        PolicyView value=active.get(path);
        if (value==null) return config.resolve(path);
        RateLimitConfig.Policy policy=new RateLimitConfig.Policy();
        policy.setMaxRequests(value.maxRequests()); policy.setWindowSeconds(value.windowSeconds()); return policy;
    }
    public Map<String,PolicyView> overrides() { return Map.copyOf(active); }
    public List<AuditView> history() {
        return jdbc.query("SELECT id,path,action,old_max_requests,old_window_seconds,new_max_requests,new_window_seconds,changed_by,changed_at FROM rate_limit_policy_audit ORDER BY id DESC LIMIT 100",
                (rs,n)->new AuditView(rs.getLong(1),rs.getString(2),rs.getString(3),(Integer)rs.getObject(4),(Integer)rs.getObject(5),
                        (Integer)rs.getObject(6),(Integer)rs.getObject(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()));
    }
    @Transactional public PolicyView put(String path, int max, int window, String actor) {
        validate(path,max,window);
        PolicyView old=active.get(path);
        LocalDateTime now=LocalDateTime.now();
        jdbc.update("INSERT INTO rate_limit_policies(path,max_requests,window_seconds,updated_by,updated_at) VALUES(?,?,?,?,?) ON CONFLICT(path) DO UPDATE SET max_requests=EXCLUDED.max_requests,window_seconds=EXCLUDED.window_seconds,updated_by=EXCLUDED.updated_by,updated_at=EXCLUDED.updated_at",
                path,max,window,actor,now);
        audit(path,"PUT",old,max,window,actor,now);
        PolicyView value=new PolicyView(path,max,window,actor,now);
        afterCommit(() -> active.put(path,value));
        return value;
    }
    @Transactional public void delete(String path,String actor) {
        validatePath(path);
        PolicyView old=active.get(path);
        jdbc.update("DELETE FROM rate_limit_policies WHERE path=?",path);
        audit(path,"DELETE",old,null,null,actor,LocalDateTime.now());
        afterCommit(() -> active.remove(path));
    }
    @Transactional public void rollback(long auditId,String actor) {
        List<AuditView> matches=jdbc.query("SELECT id,path,action,old_max_requests,old_window_seconds,new_max_requests,new_window_seconds,changed_by,changed_at FROM rate_limit_policy_audit WHERE id=?",
                (rs,n)->new AuditView(rs.getLong(1),rs.getString(2),rs.getString(3),(Integer)rs.getObject(4),(Integer)rs.getObject(5),
                        (Integer)rs.getObject(6),(Integer)rs.getObject(7),rs.getString(8),rs.getTimestamp(9).toLocalDateTime()),auditId);
        if (matches.isEmpty()) throw new IllegalArgumentException("Audit entry not found");
        AuditView entry=matches.get(0);
        if (entry.oldMaxRequests()==null) delete(entry.path(),actor);
        else put(entry.path(),entry.oldMaxRequests(),entry.oldWindowSeconds(),actor);
    }
    private void audit(String path,String action,PolicyView old,Integer max,Integer window,String actor,LocalDateTime now) {
        jdbc.update("INSERT INTO rate_limit_policy_audit(path,action,old_max_requests,old_window_seconds,new_max_requests,new_window_seconds,changed_by,changed_at) VALUES(?,?,?,?,?,?,?,?)",
                path,action,old==null?null:old.maxRequests(),old==null?null:old.windowSeconds(),max,window,actor,now);
    }
    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { action.run(); }
        });
    }
    private static void validate(String path,int max,int window) {
        validatePath(path);
        if (max<1 || window<1 || window>86400) throw new IllegalArgumentException("Limit must be positive and window 1-86400 seconds");
    }
    private static void validatePath(String path) {
        if (path==null || !path.matches("/[A-Za-z0-9/_-]{1,199}") || path.contains("//"))
            throw new IllegalArgumentException("Policy path must be an exact bounded route");
    }
}
