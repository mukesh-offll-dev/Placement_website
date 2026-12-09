package com.gces.placementcell.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gces.placementcell.entity.DeviceToken;
import com.gces.placementcell.repository.DeviceTokenRepository;
import com.google.auth.oauth2.GoogleCredentials;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sends push notifications to the student mobile app through Firebase Cloud Messaging (HTTP v1).
 *
 * Off unless FIREBASE_SERVICE_ACCOUNT_JSON is set (the service-account key JSON, raw or base64).
 * The website is unaffected either way: in-app notifications and emails are sent exactly as before;
 * this only adds a push to each phone the recipients signed in on. Tokens that Firebase reports as
 * no longer valid are removed.
 */
@Slf4j
@Service
public class PushNotificationService {

    static final String CHANNEL_ID = "placement_updates";
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final DeviceTokenRepository tokenRepository;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String rawCredentials;

    private volatile GoogleCredentials credentials;
    private volatile String projectId;
    private volatile boolean initFailed;

    public PushNotificationService(DeviceTokenRepository tokenRepository,
                                   @Value("${app.push.firebase-service-account:}") String rawCredentials) {
        this.tokenRepository = tokenRepository;
        this.rawCredentials = rawCredentials == null ? "" : rawCredentials.trim();
    }

    public boolean isConfigured() {
        return !rawCredentials.isEmpty() && !initFailed;
    }

    /** Says at startup whether push is on, so a bad FIREBASE_SERVICE_ACCOUNT_JSON shows up in the logs at once. */
    @jakarta.annotation.PostConstruct
    void logStatus() {
        if (rawCredentials.isEmpty()) {
            log.info("Push notifications: off (FIREBASE_SERVICE_ACCOUNT_JSON is not set).");
            return;
        }
        try {
            JsonNode key = json.readTree(decode(rawCredentials));
            if (!"service_account".equals(key.path("type").asText()) || key.path("private_key").asText().isEmpty()) {
                throw new IllegalArgumentException("not a service-account key");
            }
            log.info("Push notifications: on (Firebase project {}).", key.path("project_id").asText());
        } catch (Exception ex) {
            initFailed = true;
            log.warn("Push notifications: off. FIREBASE_SERVICE_ACCOUNT_JSON could not be read ({}). "
                    + "Paste the whole key file, without quotes, or its base64.", ex.getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------------ device tokens

    /** Registers (or moves to this user) a phone's token. */
    @Transactional
    public void register(Long userId, String token, String platform) {
        DeviceToken row = tokenRepository.findByToken(token).orElseGet(() -> DeviceToken.builder().token(token).build());
        row.setUserId(userId);
        row.setPlatform(platform == null || platform.isBlank() ? "ANDROID" : platform.trim().toUpperCase());
        row.setLastSeenAt(LocalDateTime.now());
        tokenRepository.save(row);
    }

    /** Removes this user's token (sign-out on the phone). */
    @Transactional
    public void unregister(Long userId, String token) {
        tokenRepository.deleteByTokenAndUserId(token, userId);
    }

    // ------------------------------------------------------------------ sending

    /** Pushes one notification to every registered phone of these users. Never throws. */
    public void push(Collection<Long> userIds, String title, String body, Map<String, String> data) {
        if (!isConfigured() || userIds == null || userIds.isEmpty()) {
            return;
        }
        List<DeviceToken> tokens;
        try {
            tokens = tokenRepository.findByUserIdIn(userIds);
        } catch (RuntimeException ex) {
            log.warn("Push skipped: could not read device tokens: {}", ex.getMessage());
            return;
        }
        if (tokens.isEmpty()) {
            return;
        }
        String accessToken = accessToken();
        if (accessToken == null) {
            return;
        }
        int sent = 0;
        int removed = 0;
        for (DeviceToken device : tokens) {
            try {
                HttpResponse<String> response = http.send(request(accessToken, device.getToken(), title, body, data),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    sent++;
                } else if (isDeadToken(response)) {
                    tokenRepository.deleteByToken(device.getToken());
                    removed++;
                } else {
                    log.warn("FCM answered {} for a device: {}", response.statusCode(), truncate(response.body()));
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                log.warn("Could not push to a device: {}", ex.getMessage());
            }
        }
        log.info("Push '{}': {} sent, {} stale token(s) removed.", title, sent, removed);
    }

    private HttpRequest request(String accessToken, String token, String title, String body, Map<String, String> data)
            throws Exception {
        // Data-only message: the app always builds the notification itself (even in the background), so it can
        // add action buttons ("Mark as read", "View drive", ...). High priority still wakes a closed app.
        Map<String, String> payload = new LinkedHashMap<>();
        if (data != null) {
            payload.putAll(data);
        }
        payload.put("title", title == null ? "" : title);
        payload.put("body", body == null ? "" : body);

        Map<String, Object> android = new LinkedHashMap<>();
        android.put("priority", "HIGH");

        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", token);
        message.put("data", payload);
        message.put("android", android);

        return HttpRequest.newBuilder(URI.create("https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + accessToken)
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("message", message))))
                .build();
    }

    /** 404 UNREGISTERED, or 400 about the token itself: the app was uninstalled or the token rotated. */
    private static boolean isDeadToken(HttpResponse<String> response) {
        String body = response.body() == null ? "" : response.body();
        return response.statusCode() == 404 || body.contains("UNREGISTERED")
                || (response.statusCode() == 400 && body.contains("registration token"));
    }

    private synchronized String accessToken() {
        try {
            if (credentials == null) {
                byte[] bytes = decode(rawCredentials);
                JsonNode node = json.readTree(bytes);
                projectId = node.path("project_id").asText("");
                if (projectId.isBlank()) {
                    throw new IllegalStateException("project_id missing from the service account JSON");
                }
                credentials = GoogleCredentials.fromStream(new ByteArrayInputStream(bytes)).createScoped(List.of(SCOPE));
            }
            credentials.refreshIfExpired();
            return credentials.getAccessToken().getTokenValue();
        } catch (Exception ex) {
            initFailed = credentials == null;
            log.warn("Push notifications are off: Firebase credentials could not be used ({}).", ex.getMessage());
            return null;
        }
    }

    /**
     * Accepts the JSON itself or its base64 (easier to paste into a hosting dashboard), also when the
     * whole value was pasted wrapped in quotes, as .env files write it ('{...}' or "{...}").
     */
    static byte[] decode(String raw) {
        String trimmed = raw.trim();
        while (trimmed.length() >= 2
                && (trimmed.charAt(0) == '\'' || trimmed.charAt(0) == '"')
                && trimmed.charAt(trimmed.length() - 1) == trimmed.charAt(0)) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        if (trimmed.startsWith("{")) {
            return trimmed.getBytes(StandardCharsets.UTF_8);
        }
        return Base64.getDecoder().decode(trimmed.replaceAll("\\s+", ""));
    }

    private static String truncate(String s) {
        return s == null ? "" : (s.length() > 300 ? s.substring(0, 300) + "…" : s);
    }
}
