package edu.cit.pescante.mindhaven.triage;

import edu.cit.pescante.mindhaven.config.AppProperties;
import edu.cit.pescante.mindhaven.user.AuditLogService;
import edu.cit.pescante.mindhaven.user.Role;
import edu.cit.pescante.mindhaven.user.StaffUser;
import edu.cit.pescante.mindhaven.user.StaffUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class SmsEscalationService {

    private static final Logger log = LoggerFactory.getLogger(SmsEscalationService.class);

    private final StaffUserRepository staffUserRepository;
    private final SmsAlertLogRepository smsAlertLogRepository;
    private final AuditLogService auditLogService;
    private final AppProperties appProperties;
    private final HttpClient httpClient;

    public SmsEscalationService(
            StaffUserRepository staffUserRepository,
            SmsAlertLogRepository smsAlertLogRepository,
            AuditLogService auditLogService,
            AppProperties appProperties
    ) {
        this.staffUserRepository = staffUserRepository;
        this.smsAlertLogRepository = smsAlertLogRepository;
        this.auditLogService = auditLogService;
        this.appProperties = appProperties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public int escalateAcuteIncident(CrisisIncident incident) {
        List<StaffUser> onCallCounselors = staffUserRepository
                .findAllByRoleAndOnCallTrueAndActiveTrue(Role.ROLE_COUNSELOR)
                .stream()
                .filter(c -> c.getMobileNumber() != null && !c.getMobileNumber().isBlank())
                .toList();

        String smsBody = "[MindHaven ACUTE ALERT] Room: " + incident.getRoomName()
                + " | Student: " + incident.getStudentHandle()
                + " | Score: " + incident.getRiskScore()
                + "/100. Open Counselor Portal to review & intervene.";

        if (onCallCounselors.isEmpty()) {
            SmsAlertLog logEntry = new SmsAlertLog();
            logEntry.setIncidentId(incident.getIncidentId());
            logEntry.setCounselorName("No On-Call Counselor Available");
            logEntry.setRecipientMobile("N/A");
            logEntry.setMessageBody(smsBody);
            logEntry.setDeliveryStatus("NO_ON_CALL_RECIPIENT");
            smsAlertLogRepository.save(logEntry);

            auditLogService.record(
                    "SYSTEM",
                    "SmsEscalationService",
                    "CRISIS_SMS_NO_RECIPIENT",
                    "Acute incident " + incident.getIncidentId() + " triggered escalation, but no active on-call counselor with a mobile number was found."
            );
            return 0;
        }

        String sid = appProperties.getSms().getTwilioAccountSid();
        String token = appProperties.getSms().getTwilioAuthToken();
        String fromNumber = appProperties.getSms().getTwilioFromNumber();
        boolean twilioConfigured = sid != null && !sid.isBlank()
                && token != null && !token.isBlank()
                && fromNumber != null && !fromNumber.isBlank();

        int dispatchedCount = 0;
        for (StaffUser counselor : onCallCounselors) {
            SmsAlertLog alert = new SmsAlertLog();
            alert.setIncidentId(incident.getIncidentId());
            alert.setCounselorId(counselor.getStaffId());
            alert.setCounselorName(counselor.getFullName());
            alert.setRecipientMobile(counselor.getMobileNumber());
            alert.setMessageBody(smsBody);

            if (twilioConfigured) {
                String ref = sendViaTwilio(sid, token, fromNumber, counselor.getMobileNumber(), smsBody);
                if (ref != null) {
                    alert.setDeliveryStatus("TWILIO_SENT");
                    alert.setProviderReference(ref);
                    dispatchedCount++;
                } else {
                    alert.setDeliveryStatus("TWILIO_FAILED");
                }
            } else {
                alert.setDeliveryStatus("DISPATCHED_LOCAL_LOG");
                alert.setProviderReference("LOCAL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                dispatchedCount++;
                log.info("MindHaven Acute SMS Alert dispatched to {} ({}): {}",
                        counselor.getFullName(), counselor.getMobileNumber(), smsBody);
            }

            smsAlertLogRepository.save(alert);
        }

        auditLogService.record(
                "SYSTEM",
                "SmsEscalationService",
                "CRISIS_SMS_ESCALATED",
                "Dispatched " + dispatchedCount + " acute alert(s) for incident " + incident.getIncidentId()
                        + " (" + incident.getStudentHandle() + " in " + incident.getRoomName() + ")."
        );
        return dispatchedCount;
    }

    private String sendViaTwilio(String sid, String token, String from, String to, String body) {
        try {
            String form = "To=" + URLEncoder.encode(to, StandardCharsets.UTF_8)
                    + "&From=" + URLEncoder.encode(from, StandardCharsets.UTF_8)
                    + "&Body=" + URLEncoder.encode(body, StandardCharsets.UTF_8);

            String basicAuth = Base64.getEncoder()
                    .encodeToString((sid + ":" + token).getBytes(StandardCharsets.UTF_8));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + sid + "/Messages.json"))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return "TWILIO-" + response.statusCode();
            }
            log.warn("Twilio SMS returned HTTP {}", response.statusCode());
            return null;
        } catch (Exception ex) {
            log.warn("Twilio SMS send failed: {}", ex.getMessage());
            return null;
        }
    }
}
