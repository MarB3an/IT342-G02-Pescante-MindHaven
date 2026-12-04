package edu.cit.pescante.mindhaven.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendMessageRequest(
        @NotBlank(message = "Message cannot be empty.")
        @Size(min = 1, max = 1000, message = "Message must be between 1 and 1000 characters.")
        String content
) {
}
