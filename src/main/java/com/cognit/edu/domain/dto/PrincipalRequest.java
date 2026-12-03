package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record PrincipalRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 300) String address,
        @NotNull @Past LocalDate birthDate,
        @NotNull UUID schoolId) {
}
