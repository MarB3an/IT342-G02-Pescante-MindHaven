package edu.cit.pescante.mindhaven.triage;

import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/student/check-ins")
@PreAuthorize("hasRole('STUDENT')")
public class StudentCheckInController {

    private final TriageCaseService triageCaseService;

    public StudentCheckInController(TriageCaseService triageCaseService) {
        this.triageCaseService = triageCaseService;
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listMyCheckIns(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(triageCaseService.listStudentCheckIns(currentUser));
    }

    @PostMapping("/{incidentId}/messages")
    public ResponseEntity<Map<String, Object>> replyToCheckIn(
            @PathVariable UUID incidentId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody InterventionMessageRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(triageCaseService.replyStudentCheckIn(incidentId, currentUser, request));
    }
}
