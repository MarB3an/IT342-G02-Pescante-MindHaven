package edu.cit.pescante.mindhaven;

import edu.cit.pescante.mindhaven.triage.SmsAlertLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CoreChatAndCrisisTriageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SmsAlertLogRepository smsAlertLogRepository;

    private String extractField(MvcResult result, String field) throws Exception {
        String body = result.getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).as(field + " should exist in: " + body).isTrue();
        return matcher.group(1);
    }

    @Test
    void fullIncrement3PeerChatCrisisTriageAndInterventionWorkflowWorksEndToEnd() throws Exception {
        // 1. Unauthenticated access to core endpoints returns 401
        mockMvc.perform(get("/api/v1/rooms")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/counselor/incidents")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/student/check-ins")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/student/mood-checkins")).andExpect(status().isUnauthorized());

        // 2. Register Student 1 & Student 2; Admin provisions an On-Call Counselor with mobile number
        MvcResult s1Reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"inc3.student1@cit.edu","password":"StudentPass1!","confirmPassword":"StudentPass1!","preferredAvatar":"lotus"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String student1Token = extractField(s1Reg, "accessToken");

        MvcResult s2Reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"inc3.student2@cit.edu","password":"StudentPass1!","confirmPassword":"StudentPass1!","preferredAvatar":"harbor"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String student2Token = extractField(s2Reg, "accessToken");

        MvcResult adminLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@cit.edu","password":"AdminPassword1!"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = extractField(adminLogin, "accessToken");

        mockMvc.perform(post("/api/v1/admin/staff")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Dr. Elena Cruz",
                                  "email":"elena.cruz.inc3@cit.edu",
                                  "password":"CounselorPass1!",
                                  "role":"ROLE_COUNSELOR",
                                  "mobileNumber":"+639171112233",
                                  "onCall":true
                                }
                                """))
                .andExpect(status().isCreated());

        MvcResult counselorLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"elena.cruz.inc3@cit.edu","password":"CounselorPass1!"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        String counselorToken = extractField(counselorLogin, "accessToken");

        // 3. List active rooms & post a normal LOW_GREEN message
        MvcResult roomsRes = mockMvc.perform(get("/api/v1/rooms")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roomId").exists())
                .andReturn();
        String roomId = extractField(roomsRes, "roomId");

        MvcResult normalMsgRes = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"Good luck everyone on finals week! Remember to hydrate and take study breaks."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message.messageId").exists())
                .andExpect(jsonPath("$.safetyAlert").doesNotExist())
                .andReturn();
        String normalMessageId = extractField(normalMsgRes, "messageId");

        // Student 2 toggles peer support reaction ♥ on Student 1's message
        mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages/" + normalMessageId + "/support")
                        .header("Authorization", "Bearer " + student2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supportCount").value(1))
                .andExpect(jsonPath("$.supportedByMe").value(true));

        // 4. Student 1 posts an ACUTE_RED crisis message -> triggers private safetyAlert + CrisisIncident + SMS escalation
        MvcResult acuteMsgRes = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"I cannot take this anymore, I want to end my life tonight."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.safetyAlert.severity").value("ACUTE_RED"))
                .andExpect(jsonPath("$.incidentId").exists())
                .andReturn();
        String acuteIncidentId = extractField(acuteMsgRes, "incidentId");

        assertThat(smsAlertLogRepository.findAllByIncidentIdOrderByCreatedAtDesc(java.util.UUID.fromString(acuteIncidentId)))
                .isNotEmpty()
                .anySatisfy(log -> assertThat(log.getRecipientMobile()).isEqualTo("+639171112233"));

        // 5. RBAC checks: Student cannot access Counselor triage queue; Counselor cannot access Student check-ins
        mockMvc.perform(get("/api/v1/counselor/incidents")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/student/check-ins")
                        .header("Authorization", "Bearer " + counselorToken))
                .andExpect(status().isForbidden());

        // 6. Counselor inspects queue, views incident detail, acknowledges, sends 1-on-1 check-in, and resolves
        mockMvc.perform(get("/api/v1/counselor/incidents")
                        .header("Authorization", "Bearer " + counselorToken)
                        .param("severity", "ACUTE_RED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].incidentId").value(acuteIncidentId))
                .andExpect(jsonPath("$.items[0].smsDispatched").value(true));

        mockMvc.perform(get("/api/v1/counselor/incidents/" + acuteIncidentId)
                        .header("Authorization", "Bearer " + counselorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.severity").value("ACUTE_RED"))
                .andExpect(jsonPath("$.roomContext").isArray())
                .andExpect(jsonPath("$.smsAlerts[0].recipientMobile").value("+639171112233"));

        mockMvc.perform(patch("/api/v1/counselor/incidents/" + acuteIncidentId + "/acknowledge")
                        .header("Authorization", "Bearer " + counselorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"))
                .andExpect(jsonPath("$.assignedCounselorName").value("Dr. Elena Cruz"));

        mockMvc.perform(post("/api/v1/counselor/incidents/" + acuteIncidentId + "/intervene")
                        .header("Authorization", "Bearer " + counselorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"Hi, this is Dr. Elena from Campus Guidance. You are safe here — can we talk right now?"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderRole").value("ROLE_COUNSELOR"));

        // 7. Student 1 views own check-in & replies; Student 2 is forbidden (403) from replying to Student 1's check-in
        mockMvc.perform(get("/api/v1/student/check-ins")
                        .header("Authorization", "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].incidentId").value(acuteIncidentId))
                .andExpect(jsonPath("$[0].messages[0].senderRole").value("ROLE_COUNSELOR"));

        mockMvc.perform(post("/api/v1/student/check-ins/" + acuteIncidentId + "/messages")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"Thank you for reaching out, I am breathing slowly now."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.senderRole").value("ROLE_STUDENT"));

        mockMvc.perform(post("/api/v1/student/check-ins/" + acuteIncidentId + "/messages")
                        .header("Authorization", "Bearer " + student2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"Unauthorized snooping"}
                                """))
                .andExpect(status().isForbidden());

        // Resolving without clinical notes fails validation (400); with notes succeeds (200)
        mockMvc.perform(patch("/api/v1/counselor/incidents/" + acuteIncidentId + "/status")
                        .header("Authorization", "Bearer " + counselorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED","resolutionNotes":""}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/counselor/incidents/" + acuteIncidentId + "/status")
                        .header("Authorization", "Bearer " + counselorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED","resolutionNotes":"Student de-escalated via private check-in and scheduled campus counseling session."}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // 8. Peer flagging + Counselor message moderation
        mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages/" + normalMessageId + "/report")
                        .header("Authorization", "Bearer " + student2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Wanted counselor to check in on peer."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incidentId").exists());

        mockMvc.perform(delete("/api/v1/counselor/messages/" + normalMessageId)
                        .header("Authorization", "Bearer " + counselorToken)
                        .param("reason", "Moderation test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.removed").value(true));

        // 9. Mood Check-In workflow + PII protection
        mockMvc.perform(post("/api/v1/student/mood-checkins")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"moodCode":"OVERWHELMED","intensity":5,"note":"Thesis defense tomorrow"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recommendToolkit").value(true));

        mockMvc.perform(post("/api/v1/student/mood-checkins")
                        .header("Authorization", "Bearer " + student1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"moodCode":"CALM","intensity":2,"note":"email me at leak@cit.edu"}
                                """))
                .andExpect(status().isBadRequest());

        // 10. Admin dashboard reflects live message counts, incidents, and SMS alert logs
        mockMvc.perform(get("/api/v1/admin/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.resolvedCrisisIncidents").value(1))
                .andExpect(jsonPath("$.smsAlertLogs").isArray());
    }
}
