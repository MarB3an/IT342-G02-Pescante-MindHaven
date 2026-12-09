package edu.cit.pescante.mindhaven.chat;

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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/rooms")
@Validated
public class ChatRoomController {

    private final ChatRoomService chatRoomService;

    public ChatRoomController(ChatRoomService chatRoomService) {
        this.chatRoomService = chatRoomService;
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listRooms() {
        return ResponseEntity.ok(chatRoomService.listActiveRooms());
    }

    @GetMapping("/{roomId}/messages")
    public ResponseEntity<Map<String, Object>> getMessages(
            @PathVariable UUID roomId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "Page index must be 0 or greater.") int page,
            @RequestParam(defaultValue = "50") @Min(value = 1, message = "Page size must be between 1 and 100.") @Max(value = 100, message = "Page size must be between 1 and 100.") int size,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(chatRoomService.getRoomMessages(roomId, currentUser, page, size));
    }

    @PostMapping("/{roomId}/messages")
    @PreAuthorize("hasAnyRole('STUDENT', 'COUNSELOR')")
    public ResponseEntity<Map<String, Object>> postMessage(
            @PathVariable UUID roomId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody SendMessageRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(chatRoomService.postMessage(roomId, currentUser, request));
    }

    @PostMapping("/{roomId}/messages/{messageId}/support")
    @PreAuthorize("hasAnyRole('STUDENT', 'COUNSELOR')")
    public ResponseEntity<Map<String, Object>> toggleSupport(
            @PathVariable UUID roomId,
            @PathVariable UUID messageId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(chatRoomService.toggleSupport(roomId, messageId, currentUser));
    }

    @PostMapping("/{roomId}/messages/{messageId}/report")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<Map<String, Object>> reportMessage(
            @PathVariable UUID roomId,
            @PathVariable UUID messageId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody(required = false) ReportMessageRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(chatRoomService.reportMessageForReview(roomId, messageId, currentUser, request));
    }
}
