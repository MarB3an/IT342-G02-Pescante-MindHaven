package edu.cit.pescante.mindhaven.triage;

import edu.cit.pescante.mindhaven.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class CrisisTriageService {

    private static final Logger log = LoggerFactory.getLogger(CrisisTriageService.class);

    public record TriageAssessment(
            RiskLevel riskLevel,
            int riskScore,
            String triageSource,
            String rationale
    ) {
    }

    private static final List<String> ACUTE_RED_PHRASES = List.of(
            "kill myself", "end my life", "want to die", "wanna die", "commit suicide",
            "suicidal", "suicide", "hurt myself", "harm myself", "self harm", "self-harm",
            "cut myself", "cutting myself", "jump off", "overdose", "don't want to live",
            "dont want to live", "no reason to live", "better off dead", "goodbye forever",
            "ending it all", "end it all", "take my own life", "hang myself"
    );

    private static final List<String> MODERATE_AMBER_PHRASES = List.of(
            "hopeless", "worthless", "can't go on", "cant go on", "can't cope", "cant cope",
            "panic attack", "breaking down", "completely alone", "nobody cares", "no one cares",
            "falling apart", "drowning in stress", "exhausted from living", "give up on everything",
            "want to disappear", "disappear forever", "too much pain", "unbearable",
            "severe anxiety", "depressed", "having a breakdown", "crying all night",
            "burnout", "overwhelmed and scared", "need help right now", "crisis"
    );

    private final AppProperties appProperties;

    public CrisisTriageService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public TriageAssessment assessMessage(String rawContent) {
        String content = rawContent == null ? "" : rawContent.trim();
        TriageAssessment heuristic = assessWithClinicalRules(content);

        String apiKey = appProperties.getTriage().getGeminiApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            try {
                TriageAssessment aiResult = assessWithGemini(content, apiKey);
                if (aiResult != null) {
                    // Safety floor: never downgrade an explicit acute self-harm phrase detected by clinical rules
                    if (heuristic.riskLevel() == RiskLevel.ACUTE_RED && aiResult.riskLevel() != RiskLevel.ACUTE_RED) {
                        return new TriageAssessment(
                                RiskLevel.ACUTE_RED,
                                Math.max(heuristic.riskScore(), aiResult.riskScore()),
                                "GEMINI_AI+CLINICAL_GUARDRAIL",
                                heuristic.rationale()
                        );
                    }
                    return aiResult;
                }
                log.error("Gemini AI triage returned unusable response; falling back to built-in clinical rules.");
                return new TriageAssessment(
                        heuristic.riskLevel(),
                        heuristic.riskScore(),
                        "CLINICAL_RULES_FALLBACK",
                        heuristic.rationale()
                );
            } catch (Exception ex) {
                log.error("Gemini AI triage external call failed ({}: {}); falling back to built-in clinical rules.",
                        ex.getClass().getSimpleName(), ex.getMessage());
                return new TriageAssessment(
                        heuristic.riskLevel(),
                        heuristic.riskScore(),
                        "CLINICAL_RULES_FALLBACK",
                        heuristic.rationale()
                );
            }
        }

        return heuristic;
    }

    public TriageAssessment assessWithClinicalRules(String content) {
        String lower = content.toLowerCase(Locale.ROOT);

        for (String phrase : ACUTE_RED_PHRASES) {
            if (lower.contains(phrase)) {
                return new TriageAssessment(
                        RiskLevel.ACUTE_RED,
                        95,
                        "CLINICAL_RULES",
                        "Acute crisis indicator detected ('" + phrase + "'). Immediate counselor escalation and de-escalation toolkit recommended."
                );
            }
        }

        int moderateHits = 0;
        String firstHit = null;
        for (String phrase : MODERATE_AMBER_PHRASES) {
            if (lower.contains(phrase)) {
                moderateHits++;
                if (firstHit == null) {
                    firstHit = phrase;
                }
            }
        }

        if (moderateHits >= 2) {
            return new TriageAssessment(
                    RiskLevel.MODERATE_AMBER,
                    76,
                    "CLINICAL_RULES",
                    "Multiple elevated emotional distress signals detected (e.g., '" + firstHit + "'). Queued for campus counselor check-in."
            );
        }
        if (moderateHits == 1) {
            return new TriageAssessment(
                    RiskLevel.MODERATE_AMBER,
                    62,
                    "CLINICAL_RULES",
                    "Elevated distress indicator detected ('" + firstHit + "'). Queued for supportive counselor review."
            );
        }

        return new TriageAssessment(
                RiskLevel.LOW_GREEN,
                12,
                "CLINICAL_RULES",
                "General peer support discussion with no acute crisis markers."
        );
    }

    private TriageAssessment assessWithGemini(String content, String apiKey) throws Exception {
        String model = appProperties.getTriage().getGeminiModel();
        String baseUrl = appProperties.getTriage().getGeminiBaseUrl().replaceAll("/+$", "");
        String endpoint = baseUrl + "/v1beta/models/" + model + ":generateContent?key=" + apiKey;

        long connectMs = Math.max(500, appProperties.getTriage().getConnectTimeoutMs());
        long readMs = Math.max(500, appProperties.getTriage().getReadTimeoutMs());
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectMs))
                .build();

        String prompt = "You are a university student mental-health crisis triage classifier. "
                + "Classify the following anonymous peer chat message into EXACTLY ONE JSON object with keys "
                + "\"riskLevel\" (LOW_GREEN, MODERATE_AMBER, or ACUTE_RED), "
                + "\"riskScore\" (integer 0-100), and \"rationale\" (1 concise clinical sentence). "
                + "Use ACUTE_RED only for imminent self-harm, suicide, or immediate danger. "
                + "Use MODERATE_AMBER for significant emotional distress, panic, hopelessness, or depression. "
                + "Use LOW_GREEN for everyday peer support or academic venting. "
                + "Message: " + content.replace("\"", "'").replace("\n", " ");

        String requestBody = "{\"contents\":[{\"parts\":[{\"text\":\""
                + escapeJson(prompt)
                + "\"}]}],\"generationConfig\":{\"responseMimeType\":\"application/json\",\"temperature\":0.1}}";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofMillis(readMs))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.error("Gemini AI triage API returned HTTP {} (model={})", response.statusCode(), model);
            return null;
        }

        String body = response.body();
        RiskLevel level = extractRiskLevel(body);
        if (level == null) {
            return null;
        }
        int score = extractRiskScore(body, level);
        String rationale = extractRationale(body, level);
        return new TriageAssessment(level, score, "GEMINI_AI", rationale);
    }

    private RiskLevel extractRiskLevel(String json) {
        if (json.contains("ACUTE_RED")) return RiskLevel.ACUTE_RED;
        if (json.contains("MODERATE_AMBER")) return RiskLevel.MODERATE_AMBER;
        if (json.contains("LOW_GREEN")) return RiskLevel.LOW_GREEN;
        return null;
    }

    private int extractRiskScore(String json, RiskLevel level) {
        Matcher m = Pattern.compile("riskScore\\\\?\"\\s*:\\s*(\\d{1,3})").matcher(json);
        if (m.find()) {
            int parsed = Integer.parseInt(m.group(1));
            return Math.max(0, Math.min(100, parsed));
        }
        return switch (level) {
            case ACUTE_RED -> 92;
            case MODERATE_AMBER -> 68;
            case LOW_GREEN -> 15;
        };
    }

    private String extractRationale(String json, RiskLevel level) {
        Matcher m = Pattern.compile("rationale\\\\?\"\\s*:\\s*\\\\?\"([^\"\\\\]{5,240})").matcher(json);
        if (m.find()) {
            return m.group(1).trim();
        }
        return switch (level) {
            case ACUTE_RED -> "Gemini AI classified message as acute crisis requiring immediate counselor attention.";
            case MODERATE_AMBER -> "Gemini AI classified message as moderate emotional distress for counselor follow-up.";
            case LOW_GREEN -> "Gemini AI classified message as general peer support.";
        };
    }

    private String escapeJson(String input) {
        return input.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", " ")
                .replace("\n", " ");
    }
}
