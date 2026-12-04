package edu.cit.pescante.mindhaven.wellness;

import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/student/mood-checkins")
@PreAuthorize("hasRole('STUDENT')")
public class MoodCheckInController {

    private final MoodCheckInService moodCheckInService;

    public MoodCheckInController(MoodCheckInService moodCheckInService) {
        this.moodCheckInService = moodCheckInService;
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listCheckIns(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(moodCheckInService.listMyMoodCheckIns(currentUser));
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
