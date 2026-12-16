package com.harshit.monitoring.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "api_consumer_keys")
public class ApiConsumerKey {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100) private String label;
    @Column(name = "key_prefix", nullable = false, length = 20) private String prefix;
    @Column(name = "key_hash", nullable = false, unique = true, length = 64) private String hash;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "revoked_at") private LocalDateTime revokedAt;
    protected ApiConsumerKey() {}
    public ApiConsumerKey(String label, String prefix, String hash) {
        this.label=label; this.prefix=prefix; this.hash=hash; this.createdAt=LocalDateTime.now();
    }
    public Long getId() { return id; }
    public String getLabel() { return label; }
    public String getPrefix() { return prefix; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getRevokedAt() { return revokedAt; }
    public boolean active() { return revokedAt == null; }
    public void revoke() { revokedAt=LocalDateTime.now(); }
}
