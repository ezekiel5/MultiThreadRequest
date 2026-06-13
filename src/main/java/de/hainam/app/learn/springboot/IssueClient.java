package de.hainam.app.learn.springboot;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;

@Slf4j
public class IssueClient {
    private final ObjectMapper mapper = new ObjectMapper();

    private final HttpClient client;
    private final Throttle throttle;


    public IssueClient(HttpClient client, Throttle throttle) {
        this.client = client;
        this.throttle = throttle;
    }

    // =====================================================
    // AUTH HELPER (IMPORTANT)
    // =====================================================
    private String basicAuthHeader() {

        String raw = CredUtil.email + ":" + CredUtil.apiToken;

        return Base64.getEncoder()
                .encodeToString(raw.getBytes());
    }

    private String authHeader() {
        return "Basic " + basicAuthHeader();
    }

    // =====================================================
    // GET PROPERTY
    // =====================================================
    public <T> T getProperty(
            String issueKey,
            String propertyKey,
            TypeReference<T> typeReference
    ) throws Exception {

        String url = CredUtil.BASE_URL +
                "/rest/api/3/issue/" +
                issueKey +
                "/properties/" +
                propertyKey;

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", authHeader())
                .header("Accept", "application/json")
                .GET()
                .build();

        HttpResponse<String> res = sendRequest(req);

        if (res == null) {
            return null;
        }

        String body = res.body();

        // Jira property wrapper: {"key": "...", "value": {...}}
        String rawValue = mapper.readTree(body)
                .get("value")
                .toString();

        return mapper.readValue(rawValue, typeReference);
    }

    // =====================================================
    // PUT PROPERTY
    // =====================================================
    public <T> void putProperty(
            String issueKey,
            String propertyKey,
            T value
    ) throws Exception {

        String url = CredUtil.BASE_URL +
                "/rest/api/3/issue/" +
                issueKey +
                "/properties/" +
                propertyKey;

        String body = mapper.writeValueAsString(value);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", authHeader())
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body))
                .build();

        sendRequest(req);
    }

    private HttpResponse<String> sendRequest(HttpRequest request) {
        int maxRetry = 3;
        long delay = 500;

        for (int attempt = 1; attempt <= maxRetry; attempt++) {

            try {
                throttle.acquire();

                HttpResponse<String> response =
                        client.send(request, HttpResponse.BodyHandlers.ofString());

                throttle.update(response.headers());

                int code = response.statusCode();

                // SUCCESS
                if (code >= 200 && code < 300) {
                    return response;
                }

                // Handle on too many request rate limit
                if (code == 429) {
                    throttle.handleOnTooManyRequestCode429(response.headers());
                }

                // Try to retry on gateway errors
                if (code == 502 || code == 503 || code == 504) {
                    Thread.sleep(delay);
                    delay *= 2;
                    continue;
                }

                log.error("HTTP error code: " + code + " occurred while send Request. Body: " + response.body());
                return null;

            } catch (Exception e) {

                if (attempt == maxRetry) {
                    log.error("Fail to send request", e);
                    return null;
                }

                try {
                    Thread.sleep(delay);
                } catch (final Exception ignored) {
                }
                delay *= 2;
            }
        }

        log.error("Request failed");
        return null;
    }
}