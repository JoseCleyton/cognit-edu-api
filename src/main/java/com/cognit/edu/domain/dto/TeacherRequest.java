package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record TeacherRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 300) String address,
        @Size(max = 20) String phone,
        @jakarta.validation.constraints.Email @Size(max = 200) String email,
        @NotNull UUID schoolId,
        UUID schoolClassId,
        UUID subjectId) {
}
