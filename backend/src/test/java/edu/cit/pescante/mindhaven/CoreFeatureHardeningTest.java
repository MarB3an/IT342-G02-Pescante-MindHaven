package edu.cit.pescante.mindhaven;

import com.sun.net.httpserver.HttpServer;
import edu.cit.pescante.mindhaven.config.AppProperties;
import edu.cit.pescante.mindhaven.triage.CrisisIncident;
import edu.cit.pescante.mindhaven.triage.CrisisIncidentRepository;
import edu.cit.pescante.mindhaven.triage.SmsAlertLog;
import edu.cit.pescante.mindhaven.triage.SmsAlertLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CoreFeatureHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppProperties appProperties;

    @Autowired
    private CrisisIncidentRepository crisisIncidentRepository;

    @Autowired
    private SmsAlertLogRepository smsAlertLogRepository;

    private String extractField(MvcResult result, String field) throws Exception {
        String body = result.getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).as(field + " should exist in: " + body).isTrue();
        return matcher.group(1);
    }

    private record TestActor(String token, String id, String email) {
    }

    private TestActor registerUniqueStudent(String prefix) throws Exception {
        String email = prefix + "." + UUID.randomUUID().toString().substring(0, 8) + "@cit.edu";
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StudentPass1!","confirmPassword":"StudentPass1!","preferredAvatar":"lotus"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return new TestActor(extractField(res, "accessToken"), extractField(res, "id"), email);
    }

    private String loginAdmin() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@cit.edu","password":"AdminPassword1!"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        return extractField(res, "accessToken");
    }

    private TestActor createAndLoginCounselor(String prefix, boolean onCall) throws Exception {
        String adminToken = loginAdmin();
        String email = prefix + "." + UUID.randomUUID().toString().substring(0, 8) + "@cit.edu";
        MvcResult created = mockMvc.perform(post("/api/v1/admin/staff")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName":"Dr. Hardening Tester",
                                  "email":"%s",
                                  "password":"CounselorPass1!",
                                  "role":"ROLE_COUNSELOR",
                                  "mobileNumber":"+639179998877",
                                  "onCall":%s
                                }
                                """.formatted(email, onCall)))
                .andExpect(status().isCreated())
                .andReturn();
        String staffId = extractField(created, "staffId");

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"CounselorPass1!"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        return new TestActor(extractField(login, "accessToken"), staffId, email);
    }

    private String getFirstActiveRoomId(String token) throws Exception {
        MvcResult roomsRes = mockMvc.perform(get("/api/v1/rooms")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return extractField(roomsRes, "roomId");
    }

    @Test
    void test01_validPeerMessageAndPaginationSucceeds() throws Exception {
        TestActor student = registerUniqueStudent("harden.valid");
        String roomId = getFirstActiveRoomId(student.token());

        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                            .header("Authorization", "Bearer " + student.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"content":"Supportive peer note number %d"}
                                    """.formatted(i)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.message.messageId").exists())
                    .andExpect(jsonPath("$.safetyAlert").doesNotExist());
        }

        mockMvc.perform(get("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student.token())
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.pagination.page").value(0))
                .andExpect(jsonPath("$.pagination.size").value(2))
                .andExpect(jsonPath("$.pagination.hasNext").value(true));
    }

    @Test
    void test02_invalidPayloadsAndMalformedParamsReturn400WithoutStackTraces() throws Exception {
        TestActor student = registerUniqueStudent("harden.invalid");
        String roomId = getFirstActiveRoomId(student.token());

        // Blank message -> 400 with fieldErrors
        MvcResult blankRes = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andReturn();
        assertThat(blankRes.getResponse().getContentAsString()).doesNotContain("java.lang", "Exception", "at edu.cit");

        // Malformed UUID -> 400 Bad Request (handled cleanly by GlobalExceptionHandler, not 500)
        MvcResult badUuid = mockMvc.perform(get("/api/v1/rooms/not-a-valid-uuid/messages")
                        .header("Authorization", "Bearer " + student.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andReturn();
        assertThat(badUuid.getResponse().getContentAsString()).doesNotContain("stackTrace");

        // Negative page & oversized page size -> 400 Bad Request via @Validated
        mockMvc.perform(get("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student.token())
                        .param("page", "-1")
                        .param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Missing required query parameter on validate endpoint -> 400 Bad Request
        mockMvc.perform(get("/api/v1/auth/reset-password/validate"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void test03_unauthenticatedRequestsToCoreEndpointsReturn401() throws Exception {
        UUID randomId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/rooms")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/rooms/" + randomId + "/messages")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/rooms/" + randomId + "/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Unauthenticated post\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/counselor/incidents")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/student/check-ins")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/student/mood-checkins")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/profile")).andExpect(status().isUnauthorized());
    }

    @Test
    void test04_crossRoleAndCrossStudentRecordAccessReturn403() throws Exception {
        TestActor studentA = registerUniqueStudent("harden.owner");
        TestActor studentB = registerUniqueStudent("harden.other");
        TestActor counselor = createAndLoginCounselor("harden.rbac", false);
        String roomId = getFirstActiveRoomId(studentA.token());

        // Student A triggers a private crisis check-in incident
        MvcResult flagged = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + studentA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"I feel completely alone and having a panic attack right now."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String incidentId = extractField(flagged, "incidentId");

        // Student B attempts to reply to Student A's check-in by changing ID -> 403 Forbidden
        mockMvc.perform(post("/api/v1/student/check-ins/" + incidentId + "/messages")
                        .header("Authorization", "Bearer " + studentB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"Trying to access another student's private check-in"}
                                """))
                .andExpect(status().isForbidden());

        // Student B attempts to access/edit Student A's profile by changing ID -> 403 Forbidden
        mockMvc.perform(get("/api/v1/profile/" + studentA.id())
                        .header("Authorization", "Bearer " + studentB.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/profile/" + studentA.id())
                        .header("Authorization", "Bearer " + studentB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bio\":\"Unauthorized update\"}"))
                .andExpect(status().isForbidden());

        // Role isolation: Student -> Counselor queue (403); Counselor -> Student check-ins (403)
        mockMvc.perform(get("/api/v1/counselor/incidents")
                        .header("Authorization", "Bearer " + studentA.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/student/check-ins")
                        .header("Authorization", "Bearer " + counselor.token()))
                .andExpect(status().isForbidden());
    }

    @Test
    void test05_nonExistentResourcesReturn404WithoutStackTraces() throws Exception {
        TestActor student = registerUniqueStudent("harden.notfound");
        TestActor counselor = createAndLoginCounselor("harden.nf", false);
        UUID missingId = UUID.randomUUID();

        MvcResult missingRoom = mockMvc.perform(get("/api/v1/rooms/" + missingId + "/messages")
                        .header("Authorization", "Bearer " + student.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andReturn();
        assertThat(missingRoom.getResponse().getContentAsString()).doesNotContain("stackTrace", "at edu.cit");

        mockMvc.perform(get("/api/v1/counselor/incidents/" + missingId)
                        .header("Authorization", "Bearer " + counselor.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void test06_geminiExternalApiFailureAndTimeoutFallBackGracefully() throws Exception {
        TestActor student = registerUniqueStudent("harden.gemini");
        String roomId = getFirstActiveRoomId(student.token());

        // Local mock server simulating Gemini returning HTTP 500
        HttpServer failingGemini = HttpServer.create(new InetSocketAddress(0), 0);
        failingGemini.createContext("/", exchange -> {
            byte[] body = "{\"error\":\"upstream service unavailable\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        failingGemini.start();

        String origKey = appProperties.getTriage().getGeminiApiKey();
        String origBase = appProperties.getTriage().getGeminiBaseUrl();
        long origRead = appProperties.getTriage().getReadTimeoutMs();
        try {
            appProperties.getTriage().setGeminiApiKey("test-fake-gemini-key");
            appProperties.getTriage().setGeminiBaseUrl("http://127.0.0.1:" + failingGemini.getAddress().getPort());
            appProperties.getTriage().setReadTimeoutMs(1000);

            // Even though Gemini returns HTTP 500, the app does not crash and falls back cleanly
            MvcResult res = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                            .header("Authorization", "Bearer " + student.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"content":"I feel hopeless and I want to hurt myself tonight."}
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.safetyAlert.severity").value("ACUTE_RED"))
                    .andExpect(jsonPath("$.incidentId").exists())
                    .andReturn();

            UUID incidentId = UUID.fromString(extractField(res, "incidentId"));
            CrisisIncident saved = crisisIncidentRepository.findById(incidentId).orElseThrow();
            assertThat(saved.getTriageSource()).isEqualTo("CLINICAL_RULES_FALLBACK");
        } finally {
            appProperties.getTriage().setGeminiApiKey(origKey);
            appProperties.getTriage().setGeminiBaseUrl(origBase);
            appProperties.getTriage().setReadTimeoutMs(origRead);
            failingGemini.stop(0);
        }
    }

    @Test
    void test07_twilioExternalApiFailureDoesNotCrashCrisisWorkflow() throws Exception {
        TestActor student = registerUniqueStudent("harden.twilio");
        createAndLoginCounselor("harden.oncall", true);
        String roomId = getFirstActiveRoomId(student.token());

        // Local mock server simulating Twilio returning HTTP 503
        HttpServer failingTwilio = HttpServer.create(new InetSocketAddress(0), 0);
        failingTwilio.createContext("/", exchange -> {
            byte[] body = "{\"message\":\"Twilio outage\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        failingTwilio.start();

        String origSid = appProperties.getSms().getTwilioAccountSid();
        String origToken = appProperties.getSms().getTwilioAuthToken();
        String origFrom = appProperties.getSms().getTwilioFromNumber();
        String origBase = appProperties.getSms().getTwilioBaseUrl();
        long origRead = appProperties.getSms().getReadTimeoutMs();
        try {
            appProperties.getSms().setTwilioAccountSid("AC_TEST_HARDENING");
            appProperties.getSms().setTwilioAuthToken("test-token-secret");
            appProperties.getSms().setTwilioFromNumber("+15005550006");
            appProperties.getSms().setTwilioBaseUrl("http://127.0.0.1:" + failingTwilio.getAddress().getPort());
            appProperties.getSms().setReadTimeoutMs(1000);

            MvcResult res = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                            .header("Authorization", "Bearer " + student.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"content":"I cannot cope anymore and want to end my life."}
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.safetyAlert.severity").value("ACUTE_RED"))
                    .andExpect(jsonPath("$.incidentId").exists())
                    .andReturn();

            UUID incidentId = UUID.fromString(extractField(res, "incidentId"));
            List<SmsAlertLog> logs = smsAlertLogRepository.findAllByIncidentIdOrderByCreatedAtDesc(incidentId);
            assertThat(logs).isNotEmpty();
            assertThat(logs).anySatisfy(l -> assertThat(l.getDeliveryStatus()).isEqualTo("TWILIO_FAILED_FALLBACK"));
        } finally {
            appProperties.getSms().setTwilioAccountSid(origSid);
            appProperties.getSms().setTwilioAuthToken(origToken);
            appProperties.getSms().setTwilioFromNumber(origFrom);
            appProperties.getSms().setTwilioBaseUrl(origBase);
            appProperties.getSms().setReadTimeoutMs(origRead);
            failingTwilio.stop(0);
        }
    }

    @Test
    void test08_counselorIncidentPaginationAndResolutionRulesEnforced() throws Exception {
        TestActor student = registerUniqueStudent("harden.triage");
        TestActor counselor = createAndLoginCounselor("harden.case", false);
        String roomId = getFirstActiveRoomId(student.token());

        MvcResult flagged = mockMvc.perform(post("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"I am having a panic attack and feeling hopeless."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String incidentId = extractField(flagged, "incidentId");

        // Paginated incident list
        mockMvc.perform(get("/api/v1/counselor/incidents")
                        .header("Authorization", "Bearer " + counselor.token())
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").isNumber());

        // Short/blank resolution notes rejected (400)
        mockMvc.perform(patch("/api/v1/counselor/incidents/" + incidentId + "/status")
                        .header("Authorization", "Bearer " + counselor.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"resolutionNotes\":\"ok\"}"))
                .andExpect(status().isBadRequest());

        // Valid resolution succeeds
        mockMvc.perform(patch("/api/v1/counselor/incidents/" + incidentId + "/status")
                        .header("Authorization", "Bearer " + counselor.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"resolutionNotes\":\"Provided supportive grounding check-in.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));

        // Business rule: cannot re-acknowledge an already resolved case (400)
        mockMvc.perform(patch("/api/v1/counselor/incidents/" + incidentId + "/acknowledge")
                        .header("Authorization", "Bearer " + counselor.token()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void test09_moodCheckInPaginationAndValidationEnforced() throws Exception {
        TestActor student = registerUniqueStudent("harden.mood");

        // Invalid intensity (out of 1..5 range) -> 400
        mockMvc.perform(post("/api/v1/student/mood-checkins")
                        .header("Authorization", "Bearer " + student.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"moodCode\":\"CALM\",\"intensity\":9,\"note\":\"Too high\"}"))
                .andExpect(status().isBadRequest());

        // Invalid mood code -> 400
        mockMvc.perform(post("/api/v1/student/mood-checkins")
                        .header("Authorization", "Bearer " + student.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"moodCode\":\"INVALID_MOOD\",\"intensity\":3,\"note\":\"Bad code\"}"))
                .andExpect(status().isBadRequest());

        // Create 3 valid check-ins and verify pagination
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/v1/student/mood-checkins")
                            .header("Authorization", "Bearer " + student.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"moodCode":"CALM","intensity":%d,"note":"Check-in %d"}
                                    """.formatted(i, i)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(get("/api/v1/student/mood-checkins")
                        .header("Authorization", "Bearer " + student.token())
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void test10_apiResponsesNeverExposePasswordOrEmailHashes() throws Exception {
        TestActor student = registerUniqueStudent("harden.noleak");
        String adminToken = loginAdmin();
        String roomId = getFirstActiveRoomId(student.token());

        String profileBody = mockMvc.perform(get("/api/v1/profile")
                        .header("Authorization", "Bearer " + student.token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String adminDashBody = mockMvc.perform(get("/api/v1/admin/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String roomBody = mockMvc.perform(get("/api/v1/rooms/" + roomId + "/messages")
                        .header("Authorization", "Bearer " + student.token()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (String payload : List.of(profileBody, adminDashBody, roomBody)) {
            assertThat(payload).doesNotContain("passwordHash", "emailHash", "tokenHash", "$2a$", "$2b$");
        }
    }
}
