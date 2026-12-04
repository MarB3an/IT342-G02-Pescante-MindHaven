package edu.cit.pescante.mindhaven.triage;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateIncidentStatusRequest(
        @NotNull(message = "Status is required.")
        IncidentStatus status,

        @Size(max = 1000, message = "Resolution notes must not exceed 1000 characters.")
        String resolutionNotes
) {
}
