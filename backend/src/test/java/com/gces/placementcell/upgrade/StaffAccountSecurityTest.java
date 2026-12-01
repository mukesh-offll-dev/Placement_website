package com.gces.placementcell.upgrade;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gces.placementcell.entity.AdminProfile;
import com.gces.placementcell.repository.AdminProfileRepository;
import com.gces.placementcell.repository.AuditLogRepository;
import com.gces.placementcell.repository.PasswordResetTokenRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Email reuse after deletion, officer email changes, admin recovery email and session invalidation. */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Staff account security")
class StaffAccountSecurityTest extends UpgradeTestSupport {

    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private AdminProfileRepository adminProfileRepository;
    @Autowired private PasswordResetTokenRepository tokenRepository;

    private ObjectNode login(String email, String password) {
        return json.createObjectNode().put("email", email).put("password", password);
    }

    private long createOfficer(Actor admin, String email, String password) throws Exception {
        return call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "Officer " + tag()).put("email", email).put("password", password), 201)
                .path("data").path("officer").path("id").asLong();
    }

    @Test
    @DisplayName("A deleted officer's email can be used again; the audit log keeps the original address")
    void deletedEmailCanBeReused() throws Exception {
        Actor admin = admin();
        String email = "reuse-" + tag() + "@example.com";
        long first = createOfficer(admin, email, "First@1234");

        call(delete("/admin/officers/" + first), admin.token(), null, 200);

        // The row is kept (history points at it) but the address is released.
        var archived = userRepository.findById(first).orElseThrow();
        assertTrue(archived.getIsDeleted());
        assertNotEquals(email, archived.getEmail());
        assertTrue(archived.getEmail().endsWith("@deleted.invalid"));
        call(post("/auth/login"), null, login(email, "First@1234"), 401);

        long second = createOfficer(admin, email, "Second@1234");
        assertNotEquals(first, second);
        call(post("/auth/login"), null, login(email, "Second@1234"), 200);

        // Audit history: who/what/when, with the original address, for the deleted account.
        var trail = auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("OFFICER", first);
        assertTrue(trail.stream().anyMatch(a -> "OFFICER_DELETE".equals(a.getAction()) && a.getDetails().contains(email)));
        assertTrue(trail.stream().anyMatch(a -> "OFFICER_CREATE".equals(a.getAction())));
    }

    @Test
    @DisplayName("Changing an officer's email: unique (any letter case), recorded, old sessions end, 409 not 500 on a clash")
    void officerEmailChange() throws Exception {
        Actor admin = admin();
        String a = "ea-" + tag() + "@example.com";
        String b = "eb-" + tag() + "@example.com";
        long idA = createOfficer(admin, a, "Start@1234");
        createOfficer(admin, b, "Start@1234");
        String oldToken = call(post("/auth/login"), null, login(a, "Start@1234"), 200).path("data").path("token").asText();

        // Taken by another officer, in a different letter case.
        call(put("/admin/officers/" + idA), admin.token(),
                json.createObjectNode().put("fullName", "A").put("email", b.toUpperCase()), 409);
        // Taken by an admin / not a real address.
        call(put("/admin/officers/" + idA), admin.token(),
                json.createObjectNode().put("fullName", "A").put("email", admin.user().getEmail()), 409);
        call(put("/admin/officers/" + idA), admin.token(),
                json.createObjectNode().put("fullName", "A").put("email", "bad"), 400);

        String c = "ec-" + tag() + "@example.com";
        JsonNode updated = call(put("/admin/officers/" + idA), admin.token(),
                json.createObjectNode().put("fullName", "A").put("email", c.toUpperCase()), 200).path("data");
        assertEquals(c, updated.path("email").asText());

        // The old session ends at once; the old address no longer signs in; the new one does.
        call(get("/admin/notifications/unread-count"), oldToken, null, 401);
        call(post("/auth/login"), null, login(a, "Start@1234"), 401);
        call(post("/auth/login"), null, login(c, "Start@1234"), 200);
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("OFFICER", idA).stream()
                .anyMatch(x -> "OFFICER_EMAIL_CHANGE".equals(x.getAction()) && x.getDetails().contains(a) && x.getDetails().contains(c)));

        // Saving without touching the email is not an "email change".
        call(put("/admin/officers/" + idA), admin.token(),
                json.createObjectNode().put("fullName", "Renamed").put("email", c), 200);
        assertEquals(1, auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("OFFICER", idA).stream()
                .filter(x -> "OFFICER_EMAIL_CHANGE".equals(x.getAction())).count());
    }

    @Test
    @DisplayName("Deactivating an officer ends the session already open, immediately")
    void deactivationEndsOpenSession() throws Exception {
        Actor admin = admin();
        String email = "live-" + tag() + "@example.com";
        long id = createOfficer(admin, email, "Start@1234");
        String token = call(post("/auth/login"), null, login(email, "Start@1234"), 200).path("data").path("token").asText();
        token = call(post("/auth/change-password"), token,
                json.createObjectNode().put("currentPassword", "Start@1234").put("newPassword", "Mine@12345"), 200)
                .path("data").path("token").asText();
        call(get("/admin/dashboard"), token, null, 200);

        call(patch("/admin/officers/" + id + "/disable"), admin.token(), null, 200);
        call(get("/admin/dashboard"), token, null, 401);
        call(get("/auth/me"), token, null, 401);

        call(patch("/admin/officers/" + id + "/enable"), admin.token(), null, 200);
        call(get("/admin/dashboard"), token, null, 200);
    }

    @Test
    @DisplayName("The session event stream needs a valid session, and an account change signals the open stream")
    void sessionEventStream() throws Exception {
        Actor admin = admin();
        call(get("/session/events"), null, null, 401);

        var started = mockMvc.perform(get("/session/events").header("Authorization", "Bearer " + admin.token())
                .accept("text/event-stream")).andReturn();
        assertTrue(started.getRequest().isAsyncStarted(), "the stream stays open for pushes");

        // A listener is registered on the token cache: evicting the user (any account change) fires it.
        var seen = new java.util.concurrent.atomic.AtomicLong();
        tokenProvider.addEvictionListener(seen::set);
        tokenProvider.evictUser(admin.user().getId(), admin.user().getEmail());
        assertEquals(admin.user().getId(), seen.get());
    }

    @Test
    @DisplayName("Admin can change the display name shown beside the avatar; officers cannot use the endpoint")
    void adminDisplayName() throws Exception {
        Actor admin = admin();
        call(put("/admin/account/name"), admin.token(), json.createObjectNode().put("name", " "), 400);
        call(put("/admin/account/name"), admin.token(), json.createObjectNode().put("name", "A"), 400);
        call(put("/admin/account/name"), officer().token(), json.createObjectNode().put("name", "Someone"), 403);

        JsonNode saved = call(put("/admin/account/name"), admin.token(),
                json.createObjectNode().put("name", "  Dr.   Head  Admin "), 200).path("data");
        assertEquals("Dr. Head Admin", saved.path("name").asText());

        // The next sign-in greets with the new name.
        String name = call(post("/auth/login"), null, login(admin.user().getEmail(), PASSWORD), 200)
                .path("data").path("fullName").asText();
        assertEquals("Dr. Head Admin", name);
        assertTrue(auditLogRepository.findAll().stream().anyMatch(a -> "ADMIN_NAME_CHANGE".equals(a.getAction())));
    }

    @Test
    @DisplayName("Admin recovery: a registered recovery email can start a reset when the sign-in email is forgotten")
    void adminRecoveryEmail() throws Exception {
        Actor admin = admin();
        String recovery = "recover-" + tag() + "@example.com";

        // Needs the current password, a real address and one that differs from the sign-in email.
        call(put("/admin/account/recovery-email"), admin.token(),
                json.createObjectNode().put("currentPassword", "Wrong@1234").put("recoveryEmail", recovery), 400);
        call(put("/admin/account/recovery-email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", admin.user().getEmail()), 400);
        call(put("/admin/account/recovery-email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", "nope"), 400);
        call(put("/admin/account/recovery-email"), officer().token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", recovery), 403);

        JsonNode saved = call(put("/admin/account/recovery-email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", recovery.toUpperCase()), 200).path("data");
        assertEquals(recovery, saved.path("recoveryEmail").asText());
        assertEquals(recovery, call(get("/admin/account"), admin.token(), null, 200).path("data").path("recoveryEmail").asText());

        // Asking with the recovery email issues a single-use link for this admin; an unknown address issues none.
        long before = tokenRepository.findByUserIdAndUsedAtIsNull(admin.user().getId()).size();
        call(post("/auth/forgot-password"), null, json.createObjectNode().put("identifier", recovery), 200);
        assertEquals(before + 1, tokenRepository.findByUserIdAndUsedAtIsNull(admin.user().getId()).size());
        long others = tokenRepository.count();
        call(post("/auth/forgot-password"), null, json.createObjectNode().put("identifier", "nobody-" + tag() + "@example.com"), 200);
        assertEquals(others, tokenRepository.count(), "the answer is the same, but no link is created");

        // Another admin cannot claim the same recovery address.
        Actor second = admin();
        call(put("/admin/account/recovery-email"), second.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", recovery), 409);

        // Removing it stops the recovery route.
        call(put("/admin/account/recovery-email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("recoveryEmail", ""), 200);
        AdminProfile profile = adminProfileRepository.findByUserId(admin.user().getId()).orElseThrow();
        assertNull(profile.getContactEmail());
    }
}
