package com.harshit.monitoring.repository;

import com.harshit.monitoring.entity.ApiConsumerKey;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApiConsumerKeyRepository extends JpaRepository<ApiConsumerKey,Long> {
    Optional<ApiConsumerKey> findByHash(String hash);
}
