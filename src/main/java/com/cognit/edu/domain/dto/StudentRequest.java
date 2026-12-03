package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record StudentRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 50) String registrationNumber,
        @Email @Size(max = 200) String email,
        @Past LocalDate birthDate,
        @NotNull UUID classId) {
}
