package com.gces.placementcell.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("FIREBASE_SERVICE_ACCOUNT_JSON formats")
class PushCredentialsDecodeTest {

    private static final String KEY = "{\n  \"type\": \"service_account\",\n  \"project_id\": \"p\"\n}";

    private static String decoded(String raw) {
        return new String(PushNotificationService.decode(raw), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Raw JSON, quoted JSON (as .env files write it) and base64 all read the same")
    void acceptsEveryPastedForm() {
        assertEquals(KEY, decoded(KEY));
        assertEquals(KEY, decoded("'" + KEY + "\n'"));
        assertEquals(KEY, decoded("\"" + KEY + "\""));
        assertEquals(KEY, decoded("  " + Base64.getEncoder().encodeToString(KEY.getBytes(StandardCharsets.UTF_8)) + "\n"));
    }
}
