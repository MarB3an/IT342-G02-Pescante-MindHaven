package edu.cit.pescante.mindhaven;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndErrorContractTest {

    @Autowired
    private MockMvc mockMvc;

    private String extractAccessToken(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"accessToken\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).as("accessToken should be present in response: " + body).isTrue();
        return matcher.group(1);
    }

    private String registerStudentAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StudentPass1!","confirmPassword":"StudentPass1!","preferredAvatar":"breeze"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return extractAccessToken(result);
    }

    private void assertNoStackTrace(String body) {
        assertThat(body)
                .doesNotContain("java.lang.")
                .doesNotContain("org.springframework.")
                .doesNotContain("Exception:")
                .doesNotContain("passwordHash")
                .doesNotContain("emailHash");
    }

    @Test
    void unauthenticatedCoreEndpointsReturn401WithConsistentJsonAndNoStackTrace() throws Exception {
        String[] protectedPaths = {
                "/api/v1/rooms",
                "/api/v1/counselor/incidents",
                "/api/v1/student/mood-checkins",
                "/api/v1/admin/dashboard"
        };

        for (String path : protectedPaths) {
            MvcResult res = mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.message").isNotEmpty())
                    .andReturn();
            assertNoStackTrace(res.getResponse().getContentAsString());
        }
    }

    @Test
    void crossRoleAccessReturns403WithConsistentJsonAndNoStackTrace() throws Exception {
        String uniqueEmail = "rbac.contract." + UUID.randomUUID() + "@cit.edu";
        String studentToken = registerStudentAndGetToken(uniqueEmail);

        MvcResult counselorAttempt = mockMvc.perform(get("/api/v1/counselor/incidents")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andReturn();
        assertNoStackTrace(counselorAttempt.getResponse().getContentAsString());

        MvcResult adminAttempt = mockMvc.perform(get("/api/v1/admin/dashboard")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andReturn();
        assertNoStackTrace(adminAttempt.getResponse().getContentAsString());
    }

    @Test
    void malformedJsonPayloadReturns400ApiErrorWithoutStackTrace() throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{malformed-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Malformed JSON request payload."))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/login"))
                .andReturn();

        assertNoStackTrace(res.getResponse().getContentAsString());
    }

    @Test
    void corsPreflightAllowsConfiguredFrontendOriginAndRejectsUntrustedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/health")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));

        mockMvc.perform(options("/api/v1/health")
                        .header("Origin", "https://untrusted.example.com")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void fiveFailedLoginsTrigger423AccountLockout() throws Exception {
        String email = "lockout.contract." + UUID.randomUUID() + "@cit.edu";
        registerStudentAndGetToken(email);

        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"%s","password":"WrongPassword1!"}
                                    """.formatted(email)))
                    .andExpect(status().isUnauthorized());
        }

        // After 5 failed attempts, subsequent login is rejected with 423 Locked
        MvcResult lockedRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"WrongPassword1!"}
                                """.formatted(email)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.status").value(423))
                .andReturn();
        assertNoStackTrace(lockedRes.getResponse().getContentAsString());

        // Even with the correct password, the locked account remains rejected with 423
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StudentPass1!"}
                                """.formatted(email)))
                .andExpect(status().isLocked());
    }

    @Test
    void duplicateRegistrationReturns409ConflictWithCleanJsonContract() throws Exception {
        String email = "duplicate.contract." + UUID.randomUUID() + "@cit.edu";
        registerStudentAndGetToken(email);

        MvcResult dupRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StudentPass1!","confirmPassword":"StudentPass1!"}
                                """.formatted(email.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/register"))
                .andReturn();

        assertNoStackTrace(dupRes.getResponse().getContentAsString());
    }
}
