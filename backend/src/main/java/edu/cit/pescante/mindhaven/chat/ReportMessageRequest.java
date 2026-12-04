package edu.cit.pescante.mindhaven.chat;

import jakarta.validation.constraints.Size;

public record ReportMessageRequest(
        @Size(max = 300, message = "Reason must not exceed 300 characters.")
        String reason
) {
}
