package edu.cit.pescante.mindhaven.triage;

import edu.cit.pescante.mindhaven.chat.ChatRoomService;
import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/counselor")
@PreAuthorize("hasRole('COUNSELOR')")
@Validated
public class CounselorTriageController {

    private final TriageCaseService triageCaseService;
    private final ChatRoomService chatRoomService;

    public CounselorTriageController(TriageCaseService triageCaseService, ChatRoomService chatRoomService) {
        this.triageCaseService = triageCaseService;
        this.chatRoomService = chatRoomService;
    }

    @GetMapping("/incidents")
    public ResponseEntity<Map<String, Object>> listIncidents(
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) RiskLevel severity,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "Page index must be 0 or greater.") int page,
            @RequestParam(defaultValue = "15") @Min(value = 1, message = "Page size must be between 1 and 100.") @Max(value = 100, message = "Page size must be between 1 and 100.") int size
    ) {
        return ResponseEntity.ok(triageCaseService.listIncidentsForCounselor(status, severity, page, size));
    }

    @GetMapping("/incidents/{incidentId}")
    public ResponseEntity<Map<String, Object>> getIncidentDetail(@PathVariable UUID incidentId) {
        return ResponseEntity.ok(triageCaseService.getIncidentDetail(incidentId));
    }

    @PatchMapping("/incidents/{incidentId}/acknowledge")
    public ResponseEntity<Map<String, Object>> acknowledgeIncident(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(triageCaseService.acknowledgeIncident(incidentId, currentUser));
    }

    @PatchMapping("/incidents/{incidentId}/status")
    public ResponseEntity<Map<String, Object>> updateIncidentStatus(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateIncidentStatusRequest request
    ) {
        return ResponseEntity.ok(triageCaseService.updateIncidentStatus(incidentId, currentUser, request));
    }

    @PostMapping("/incidents/{incidentId}/intervene")
    public ResponseEntity<Map<String, Object>> sendIntervention(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody InterventionMessageRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(triageCaseService.sendCounselorIntervention(incidentId, currentUser, request));
    }

    @DeleteMapping("/messages/{messageId}")
    public ResponseEntity<Map<String, Object>> moderateMessage(
            @PathVariable UUID messageId,
            @RequestParam(required = false) String reason,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(chatRoomService.removeMessage(messageId, currentUser, reason));
    }
}
