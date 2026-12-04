package edu.cit.pescante.mindhaven.wellness;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateMoodCheckInRequest(
        @NotBlank(message = "Mood selection is required.")
        @Size(max = 32, message = "Invalid mood code.")
        String moodCode,

        @Min(value = 1, message = "Intensity must be between 1 and 5.")
        @Max(value = 5, message = "Intensity must be between 1 and 5.")
        int intensity,

        @Size(max = 240, message = "Reflection note must not exceed 240 characters.")
        String note
) {
}
