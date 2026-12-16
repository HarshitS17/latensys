package com.harshit.monitoring;

import com.harshit.monitoring.service.ConsumerKeyService;
import com.harshit.monitoring.service.PolicyService;
import com.harshit.monitoring.config.RateLimitConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties={"alerts.enabled=false","retention.enabled=false","api-keys.enabled=true",
        "app.upstream-url=http://127.0.0.1:1","security.admin.username=admin",
        "security.admin.password-hash=$2y$10$CcpVfYYGx2.BEzGxVJ/2xudb2CV24UMbqZp0VJVtedZPnK8ph9d3S"})
class V11FeaturesTest {
    @Container static PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:16.6-alpine");
    @Container static GenericContainer<?> redis=new GenericContainer<>("redis:7.4.1-alpine").withExposedPorts(6379);
    @DynamicPropertySource static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",postgres::getJdbcUrl);
        registry.add("spring.datasource.username",postgres::getUsername);
        registry.add("spring.datasource.password",postgres::getPassword);
        registry.add("spring.data.redis.host",redis::getHost);
        registry.add("spring.data.redis.port",()->redis.getMappedPort(6379));
    }
    @Autowired MockMvc mvc;
    @Autowired ConsumerKeyService keys;
    @Autowired PolicyService policies;
    @Autowired JdbcTemplate jdbc;
    @Autowired RateLimitConfig startupPolicies;

    @Test @WithMockUser(username="admin",roles="ADMIN")
    void keysSeparateSharedIpTrafficAndRevokeImmediately() throws Exception {
        var a=keys.create("client a"); var b=keys.create("client b");
        assertThat(a.secret()).startsWith("lat_");
        assertThat(jdbc.queryForObject("SELECT key_hash FROM api_consumer_keys WHERE id=?",String.class,a.metadata().id()))
                .doesNotContain(a.secret());
        Long before = jdbc.queryForObject("SELECT count(*) FROM api_request_logs",Long.class);
        mvc.perform(get("/app/hello").header("X-Forwarded-For","198.51.100.1"))
                .andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM api_request_logs",Long.class)).isEqualTo(before);
        for(int i=0;i<5;i++) mvc.perform(get("/app/hello").header("X-API-Key",a.secret())
                .header("X-Real-IP","198.51.100."+i)).andExpect(status().isBadGateway());
        mvc.perform(get("/app/hello").header("X-API-Key",a.secret())).andExpect(status().isTooManyRequests());
        mvc.perform(get("/app/hello").header("X-API-Key",b.secret())).andExpect(status().isBadGateway());
        keys.revoke(a.metadata().id());
        mvc.perform(get("/app/hello").header("X-API-Key",a.secret())).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/consumer-keys")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(a.secret()))));
        mvc.perform(post("/admin/consumer-keys").contentType("application/json").content("{\"label\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/consumer-keys").with(csrf()).contentType("application/json").content("{\"label\":\"x\"}"))
                .andExpect(status().isCreated());
    }

    @Test @WithMockUser(username="admin",roles="ADMIN")
    void persistedPolicyTakesEffectAndRollbackRestoresDefault() throws Exception {
        var key=keys.create("policy client");
        var changed=policies.put("/app/hello",2,60,"admin");
        assertThat(policies.resolve("/app/hello").getMaxRequests()).isEqualTo(2);
        PolicyService reloaded = new PolicyService(jdbc,startupPolicies);
        reloaded.load();
        assertThat(reloaded.resolve("/app/hello").getMaxRequests()).isEqualTo(2);
        mvc.perform(put("/admin/policies").param("path","/app/hello").contentType("application/json")
                .content("{\"maxRequests\":3,\"windowSeconds\":60}"))
                .andExpect(status().isForbidden());
        for(int i=0;i<2;i++) mvc.perform(get("/app/hello").header("X-API-Key",key.secret()))
                .andExpect(status().isBadGateway());
        mvc.perform(get("/app/hello").header("X-API-Key",key.secret())).andExpect(status().isTooManyRequests());
        mvc.perform(get("/monitor/rate-limit")).andExpect(status().isOk())
                .andExpect(jsonPath("$.overrides['/app/hello'].maxRequests").value(2));
        long id=policies.history().get(0).id();
        policies.rollback(id,"admin");
        assertThat(policies.resolve("/app/hello").getMaxRequests()).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rate_limit_policy_audit",Integer.class)).isGreaterThanOrEqualTo(2);
        mvc.perform(get("/app/hello").header("X-API-Key",key.secret())).andExpect(status().isBadGateway());
    }
}
