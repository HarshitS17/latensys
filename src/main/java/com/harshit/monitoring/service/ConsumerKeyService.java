package com.harshit.monitoring.service;

import com.harshit.monitoring.entity.ApiConsumerKey;
import com.harshit.monitoring.repository.ApiConsumerKeyRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsumerKeyService {
    public record KeyView(Long id, String label, String prefix, java.time.LocalDateTime createdAt,
                          java.time.LocalDateTime revokedAt) {}
    public record CreatedKey(KeyView metadata, String secret) {}
    private final ApiConsumerKeyRepository repository;
    private final SecureRandom random = new SecureRandom();
    private final boolean enabled;
    public ConsumerKeyService(ApiConsumerKeyRepository repository, @Value("${api-keys.enabled:false}") boolean enabled) {
        this.repository=repository; this.enabled=enabled;
    }
    public boolean enabled() { return enabled; }
    @Transactional
    public CreatedKey create(String label) {
        if (label == null || label.isBlank() || label.length() > 100) throw new IllegalArgumentException("Label must be 1-100 characters");
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String secret = "lat_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        ApiConsumerKey key = repository.save(new ApiConsumerKey(label.trim(), secret.substring(0, 12), hash(secret)));
        return new CreatedKey(view(key), secret);
    }
    public List<KeyView> list() { return repository.findAll().stream().map(ConsumerKeyService::view).toList(); }
    @Transactional
    public boolean revoke(long id) {
        return repository.findById(id).map(key -> { if (key.active()) key.revoke(); return true; }).orElse(false);
    }
    public Long authenticate(String secret) {
        if (secret == null || !secret.matches("lat_[A-Za-z0-9_-]{43}")) return null;
        return repository.findByHash(hash(secret)).filter(ApiConsumerKey::active).map(ApiConsumerKey::getId).orElse(null);
    }
    private static KeyView view(ApiConsumerKey key) {
        return new KeyView(key.getId(), key.getLabel(), key.getPrefix(), key.getCreatedAt(), key.getRevokedAt());
    }
    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
