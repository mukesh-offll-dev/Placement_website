package com.gces.placementcell.upgrade;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.gces.placementcell.entity.Department;
import com.gces.placementcell.repository.DeviceTokenRepository;
import com.gces.placementcell.service.PushNotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.util.Collection;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** The student mobile app registers its push token; each student notification is also pushed. */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Student devices and push")
class DevicePushTest extends UpgradeTestSupport {

    @Autowired private DeviceTokenRepository tokenRepository;
    @SpyBean private PushNotificationService pushService;

    private ObjectNode token(String value) {
        return json.createObjectNode().put("token", value).put("platform", "android");
    }

    @Test
    @DisplayName("Register, move to another student, unregister; staff and bad tokens refused")
    void registerMoveUnregister() throws Exception {
        Department dept = newDepartment();
        Student a = student(dept);
        Student b = student(dept);
        String value = "fcm:" + tag() + "_APA91b-x.y";

        call(post("/student/devices"), a.token(), token(value), 200);
        assertEquals(a.user().getId(), tokenRepository.findByToken(value).orElseThrow().getUserId());
        assertEquals("ANDROID", tokenRepository.findByToken(value).orElseThrow().getPlatform());

        // Registering again is idempotent; another student signing in on the same phone takes it over.
        call(post("/student/devices"), a.token(), token(value), 200);
        call(post("/student/devices"), b.token(), token(value), 200);
        assertEquals(b.user().getId(), tokenRepository.findByToken(value).orElseThrow().getUserId());

        // Only the current owner can remove it.
        call(post("/student/devices/unregister"), a.token(), token(value), 200);
        assertTrue(tokenRepository.findByToken(value).isPresent());
        call(post("/student/devices/unregister"), b.token(), token(value), 200);
        assertTrue(tokenRepository.findByToken(value).isEmpty());

        call(post("/student/devices"), admin().token(), token(value), 403);
        call(post("/student/devices"), null, token(value), 401);
        call(post("/student/devices"), a.token(), token("bad token <script>"), 400);
        call(post("/student/devices"), a.token(), token(""), 400);
    }

    @Test
    @DisplayName("A notification is pushed to the student recipients only, with its link and type")
    void notificationIsPushedToStudents() throws Exception {
        doReturn(true).when(pushService).isConfigured();
        doNothing().when(pushService).push(anyCollection(), anyString(), anyString(), anyMap());

        Department dept = newDepartment();
        Student s = student(dept);
        ObjectNode req = json.createObjectNode().put("audience", "STUDENTS").put("department", dept.getCode())
                .put("title", "Drive " + tag()).put("message", "Report at 10 AM.").put("sendEmail", false);
        call(post("/admin/notifications/send"), admin().token(), req, 200);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> data = ArgumentCaptor.forClass(Map.class);
        verify(pushService, timeout(8000)).push(ids.capture(), eq(req.path("title").asText()),
                eq("Report at 10 AM."), data.capture());
        assertEquals(java.util.List.of(s.user().getId()), java.util.List.copyOf(ids.getValue()));
        assertEquals("ANNOUNCEMENT", data.getValue().get("type"));
        assertNotNull(data.getValue().get("notificationId"));
    }

    @Test
    @DisplayName("Without Firebase credentials push is off and nothing is sent")
    void offWithoutCredentials() {
        PushNotificationService off = new PushNotificationService(tokenRepository, "");
        assertFalse(off.isConfigured());
        assertDoesNotThrow(() -> off.push(java.util.List.of(1L), "t", "b", Map.of()));
    }
}
