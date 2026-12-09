package edu.cit.pescante.mindhaven.wellness;

import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/student/mood-checkins")
@PreAuthorize("hasRole('STUDENT')")
@Validated
public class MoodCheckInController {

    private final MoodCheckInService moodCheckInService;

    public MoodCheckInController(MoodCheckInService moodCheckInService) {
        this.moodCheckInService = moodCheckInService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> listCheckIns(
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "Page index must be 0 or greater.") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "Page size must be between 1 and 100.") @Max(value = 100, message = "Page size must be between 1 and 100.") int size,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(moodCheckInService.listMyMoodCheckIns(currentUser, page, size));
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> createCheckIn(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateMoodCheckInRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(moodCheckInService.recordMoodCheckIn(currentUser, request));
    }
}
