package com.gces.placementcell.upgrade;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gces.placementcell.repository.AuditLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Admin-managed placement officer accounts, and the admin's own email/password settings. */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Placement officer management and admin account settings")
class OfficerManagementTest extends UpgradeTestSupport {

    @Autowired private AuditLogRepository auditLogRepository;

    private ObjectNode login(String email, String password) {
        return json.createObjectNode().put("email", email).put("password", password);
    }

    @Test
    @DisplayName("Admin creates an officer with a chosen password; it is hashed, must be changed, and works for sign-in")
    void createWithChosenPassword() throws Exception {
        Actor admin = admin();
        String email = "off-" + tag() + "@example.com";
        ObjectNode body = json.createObjectNode().put("fullName", "Olivia Officer").put("email", email.toUpperCase())
                .put("password", "Chosen@1234");
        JsonNode created = call(post("/admin/officers"), admin.token(), body, 201).path("data");

        assertTrue(created.path("temporaryPassword").isNull(), "a chosen password is never echoed back");
        assertEquals(email, created.path("officer").path("email").asText());
        assertEquals("Placement Officer", created.path("officer").path("designation").asText());
        long id = created.path("officer").path("id").asLong();

        String hash = userRepository.findById(id).orElseThrow().getPasswordHash();
        assertNotEquals("Chosen@1234", hash);
        assertTrue(passwordEncoder.matches("Chosen@1234", hash));

        JsonNode signedIn = call(post("/auth/login"), null, login(email, "Chosen@1234"), 200).path("data");
        assertEquals("PLACEMENT_OFFICER", signedIn.path("role").asText());
        assertTrue(signedIn.path("passwordChangeRequired").asBoolean());

        // The audit trail records the action, never a password.
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("OFFICER", id).stream()
                .anyMatch(a -> "OFFICER_CREATE".equals(a.getAction())));
        assertTrue(auditLogRepository.findAll().stream().noneMatch(a -> a.getDetails() != null && a.getDetails().contains("Chosen@1234")));
    }

    @Test
    @DisplayName("Without a chosen password a temporary one is generated once; weak or duplicate input is refused")
    void generatedPasswordAndValidation() throws Exception {
        Actor admin = admin();
        String email = "gen-" + tag() + "@example.com";
        JsonNode created = call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "Gen Officer").put("email", email), 201).path("data");
        String temp = created.path("temporaryPassword").asText();
        assertEquals(12, temp.length());
        call(post("/auth/login"), null, login(email, temp), 200);

        String listed = call(get("/admin/officers"), admin.token(), null, 200).toString();
        assertFalse(listed.contains(temp), "never returned again");
        assertTrue(listed.contains(email));

        call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "Dup").put("email", email), 409);
        call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "Weak").put("email", "weak-" + tag() + "@example.com").put("password", "short"), 400);
        call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "").put("email", "x-" + tag() + "@example.com"), 400);
    }

    @Test
    @DisplayName("Edit, deactivate, activate, reset password and delete; each takes effect on the next request")
    void lifecycle() throws Exception {
        Actor admin = admin();
        String email = "life-" + tag() + "@example.com";
        JsonNode created = call(post("/admin/officers"), admin.token(),
                json.createObjectNode().put("fullName", "Life Officer").put("email", email).put("password", "Start@1234"), 201).path("data");
        long id = created.path("officer").path("id").asLong();
        String officerToken = call(post("/auth/login"), null, login(email, "Start@1234"), 200).path("data").path("token").asText();

        // Edit: name, designation and email.
        String newEmail = "life2-" + tag() + "@example.com";
        JsonNode updated = call(put("/admin/officers/" + id), admin.token(),
                json.createObjectNode().put("fullName", "Renamed Officer").put("email", newEmail).put("designation", "Head of Placements"), 200).path("data");
        assertEquals("Renamed Officer", updated.path("fullName").asText());
        assertEquals("Head of Placements", updated.path("designation").asText());
        assertEquals(newEmail, updated.path("email").asText());
        call(post("/auth/login"), null, login(email, "Start@1234"), 401);
        officerToken = call(post("/auth/login"), null, login(newEmail, "Start@1234"), 200).path("data").path("token").asText();

        // Deactivate: the token and the login stop working immediately; activate restores them.
        call(patch("/admin/officers/" + id + "/disable"), admin.token(), null, 200);
        call(get("/admin/dashboard"), officerToken, null, 401);
        call(post("/auth/login"), null, login(newEmail, "Start@1234"), 403);
        assertFalse(call(get("/admin/officers"), admin.token(), null, 200).toString().isEmpty());
        call(patch("/admin/officers/" + id + "/enable"), admin.token(), null, 200);
        officerToken = call(post("/auth/login"), null, login(newEmail, "Start@1234"), 200).path("data").path("token").asText();
        // A new officer is held on the change-password step until they pick their own password.
        call(get("/admin/dashboard"), officerToken, null, 403);
        officerToken = call(post("/auth/change-password"), officerToken,
                json.createObjectNode().put("currentPassword", "Start@1234").put("newPassword", "Changed@1234"), 200)
                .path("data").path("token").asText();
        call(get("/admin/dashboard"), officerToken, null, 200);

        // Reset: old password stops working, the temporary one works and forces a change.
        String temp = call(post("/admin/officers/" + id + "/reset-password"), admin.token(), null, 200)
                .path("data").path("temporaryPassword").asText();
        call(post("/auth/login"), null, login(newEmail, "Start@1234"), 401);
        assertTrue(call(post("/auth/login"), null, login(newEmail, temp), 200).path("data").path("passwordChangeRequired").asBoolean());

        // Delete: gone from the list and cannot sign in; the row is kept (soft delete).
        call(delete("/admin/officers/" + id), admin.token(), null, 200);
        assertFalse(call(get("/admin/officers"), admin.token(), null, 200).toString().contains(newEmail));
        call(post("/auth/login"), null, login(newEmail, temp), 401);
        assertTrue(userRepository.findById(id).orElseThrow().getIsDeleted());
        call(put("/admin/officers/" + id), admin.token(),
                json.createObjectNode().put("fullName", "X").put("email", newEmail), 404);
    }

    @Test
    @DisplayName("Only admins manage officers; the endpoints never touch admins, faculty or students")
    void accessControl() throws Exception {
        Actor admin = admin();
        Actor officer = officer();
        ObjectNode body = json.createObjectNode().put("fullName", "N").put("email", "n-" + tag() + "@example.com");

        call(get("/admin/officers"), officer.token(), null, 403);
        call(post("/admin/officers"), officer.token(), body, 403);
        call(delete("/admin/officers/" + officer.user().getId()), officer.token(), null, 403);
        call(get("/admin/officers"), faculty(null).token(), null, 403);
        call(get("/admin/officers"), student(newDepartment()).token(), null, 403);
        call(get("/admin/officers"), null, null, 401);

        // An admin id (or a student id) is "not found" here, so these routes cannot remove an admin.
        call(delete("/admin/officers/" + admin.user().getId()), admin.token(), null, 404);
        call(patch("/admin/officers/" + admin.user().getId() + "/disable"), admin.token(), null, 404);
        call(post("/admin/officers/" + admin.user().getId() + "/reset-password"), admin.token(), null, 404);
        assertTrue(userRepository.findById(admin.user().getId()).orElseThrow().getIsActive());
    }

    @Test
    @DisplayName("Admin changes their own email (current password required) and password; old credentials stop working")
    void adminAccountSettings() throws Exception {
        Actor admin = admin();
        String oldEmail = admin.user().getEmail();
        String newEmail = "admin-" + tag() + "@example.com";

        call(put("/admin/account/email"), admin.token(),
                json.createObjectNode().put("currentPassword", "Wrong@1234").put("newEmail", newEmail), 400);
        call(put("/admin/account/email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("newEmail", "not-an-email"), 400);
        call(put("/admin/account/email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("newEmail", officer().user().getEmail()), 400);

        JsonNode changed = call(put("/admin/account/email"), admin.token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("newEmail", newEmail.toUpperCase()), 200).path("data");
        assertEquals(newEmail, changed.path("email").asText());
        String freshToken = changed.path("token").asText();

        call(get("/admin/dashboard"), admin.token(), null, 401);
        call(get("/admin/dashboard"), freshToken, null, 200);
        call(post("/auth/login"), null, login(oldEmail, PASSWORD), 401);
        call(post("/auth/login"), null, login(newEmail, PASSWORD), 200);

        // Password change: shared endpoint; the old password stops working.
        ObjectNode pw = json.createObjectNode().put("currentPassword", PASSWORD).put("newPassword", "Brand@NewPass1");
        JsonNode afterPw = call(post("/auth/change-password"), freshToken, pw, 200).path("data");
        call(post("/auth/login"), null, login(newEmail, PASSWORD), 401);
        call(post("/auth/login"), null, login(newEmail, "Brand@NewPass1"), 200);
        call(get("/admin/dashboard"), afterPw.path("token").asText(), null, 200);

        // Officers cannot use the admin-only email endpoint.
        call(put("/admin/account/email"), officer().token(),
                json.createObjectNode().put("currentPassword", PASSWORD).put("newEmail", "o-" + tag() + "@example.com"), 403);
    }
}
