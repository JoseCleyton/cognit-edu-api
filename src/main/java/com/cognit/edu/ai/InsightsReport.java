package com.cognit.edu.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Structured output expected from the model; validated before being stored. */
public record InsightsReport(
        @NotBlank @Size(max = 1500) String summary,
        @NotEmpty @Size(max = 10) List<@Valid RootCause> rootCauses,
        @NotEmpty @Size(max = 10) List<@Valid ActionItem> actionPlan,
        @Size(max = 6) List<@Valid GroupStrategy> groups) {

    public record RootCause(
            @NotBlank @Size(max = 20) String descriptorCode,
            @NotBlank @Size(max = 800) String misconception) {
    }

    public record ActionItem(
            @NotBlank @Size(max = 600) String action,
            @NotBlank @Pattern(regexp = "HIGH|MEDIUM|LOW") String priority,
            @NotBlank @Size(max = 100) String timeframe) {
    }

    public record GroupStrategy(
            @NotBlank @Size(max = 40) String label,
            @NotBlank @Size(max = 800) String strategy) {
    }
}
