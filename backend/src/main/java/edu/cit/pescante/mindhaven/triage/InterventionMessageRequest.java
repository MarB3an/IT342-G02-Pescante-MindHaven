package edu.cit.pescante.mindhaven.triage;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InterventionMessageRequest(
        @NotBlank(message = "Message content is required.")
        @Size(min = 1, max = 1000, message = "Message must be between 1 and 1000 characters.")
        String content
) {
}
