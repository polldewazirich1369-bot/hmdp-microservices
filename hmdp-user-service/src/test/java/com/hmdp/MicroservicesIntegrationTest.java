package com.hmdp;

import com.hmdp.dto.Result;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Gateway integration tests. Enable with env MICRO_IT=true when full stack is running.
 */
@EnabledIfEnvironmentVariable(named = "MICRO_IT", matches = "true")
class MicroservicesIntegrationTest {

    private final TestRestTemplate restTemplate = new TestRestTemplate();

    private String baseUrl() {
        return System.getenv().getOrDefault("GATEWAY_BASE_URL", "http://127.0.0.1:9000");
    }

    @Test
    void shopTypeListViaGateway() {
        ResponseEntity<Result> response = restTemplate.getForEntity(baseUrl() + "/shop-type/list", Result.class);
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
    }

    @Test
    void shopDetailViaGateway() {
        ResponseEntity<Result> response = restTemplate.getForEntity(baseUrl() + "/shop/1", Result.class);
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
    }

    @Test
    void blogHotViaGateway() {
        ResponseEntity<Result> response = restTemplate.getForEntity(baseUrl() + "/blog/hot?current=1", Result.class);
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
    }

    @Test
    void searchViaGateway() {
        ResponseEntity<Result> response = restTemplate.getForEntity(baseUrl() + "/search?q=茶", Result.class);
        assertNotNull(response.getBody());
        assertTrue(Boolean.TRUE.equals(response.getBody().getSuccess()));
    }

    @Test
    void gatewayHealthViaGateway() {
        ResponseEntity<String> response = restTemplate.getForEntity(baseUrl() + "/actuator/health", String.class);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("UP"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "LOGIN_CODE", matches = ".+")
    void loginAndMeViaGateway() {
        String phone = "13456789011";
        restTemplate.postForEntity(baseUrl() + "/user/code?phone=" + phone, null, Result.class);

        String code = System.getenv("LOGIN_CODE");
        String body = "{\"phone\":\"" + phone + "\",\"code\":\"" + code + "\"}";
        ResponseEntity<Result> login = restTemplate.postForEntity(baseUrl() + "/user/login", body, Result.class);
        assertNotNull(login.getBody());
        assertTrue(Boolean.TRUE.equals(login.getBody().getSuccess()));

        HttpHeaders headers = new HttpHeaders();
        headers.set("authorization", extractToken(login.getBody()));
        ResponseEntity<Result> me = restTemplate.exchange(
                baseUrl() + "/user/me", HttpMethod.GET, new HttpEntity<>(headers), Result.class);
        assertNotNull(me.getBody());
        assertTrue(Boolean.TRUE.equals(me.getBody().getSuccess()));
    }

    @SuppressWarnings("unchecked")
    private String extractToken(Result body) {
        Object data = body.getData();
        if (data instanceof java.util.Map) {
            Object token = ((java.util.Map<String, Object>) data).get("accessToken");
            return token != null ? token.toString() : null;
        }
        return data != null ? data.toString() : null;
    }
}
