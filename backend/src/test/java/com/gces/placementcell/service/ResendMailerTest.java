package com.gces.placementcell.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Mailer: Resend when RESEND_API_KEY is set")
class ResendMailerTest {

    private HttpServer server;
    private final AtomicReference<String> auth = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/emails", ex -> {
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = "{\"id\":\"x\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status.get(), out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private EmailJsMailer mailer() {
        // No EmailJS settings at all: Resend alone makes it configured.
        EmailJsMailer m = new EmailJsMailer("", "", "", "", 0);
        m.useResend("re_test", "GCES Placement <no-reply@mail.gces.net.in>",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/emails");
        return m;
    }

    @Test
    @DisplayName("Posts from/to/subject/text with the bearer key and a greeting")
    void sends() throws Exception {
        EmailJsMailer m = mailer();
        assertTrue(m.isConfigured());
        m.send("asha@example.com", "Asha", "Your password reset code: 123456\n", "Your reset code is: 123456\n<b>");

        assertEquals("Bearer re_test", auth.get());
        JsonNode sent = new ObjectMapper().readTree(body.get());
        assertEquals("GCES Placement <no-reply@mail.gces.net.in>", sent.get("from").asText());
        assertEquals("asha@example.com", sent.get("to").get(0).asText());
        assertEquals("Your password reset code: 123456", sent.get("subject").asText());
        assertTrue(sent.get("text").asText().startsWith("Hello Asha,\n\nYour reset code is: 123456"));
        assertTrue(sent.get("html").asText().contains("&lt;b&gt;"));
    }

    @Test
    @DisplayName("A refused message throws, so callers can report it")
    void refused() {
        status.set(403);
        EmailJsMailer m = mailer();
        EmailJsMailer.EmailDeliveryException ex = assertThrows(EmailJsMailer.EmailDeliveryException.class,
                () -> m.send("asha@example.com", null, "s", "b"));
        assertTrue(ex.getMessage().startsWith("Resend answered 403"));
    }

    @Test
    @DisplayName("Without a Resend key nor EmailJS settings nothing is configured")
    void notConfigured() {
        assertFalse(new EmailJsMailer("", "", "", "", 0).isConfigured());
    }
}
