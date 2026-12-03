package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.Student;
import java.time.LocalDate;
import java.util.UUID;

public record StudentResponse(UUID id, String name, String registrationNumber, String email, LocalDate birthDate,
                              UUID classId) {

    public static StudentResponse from(Student s) {
        return new StudentResponse(s.getId(), s.getName(), s.getRegistrationNumber(), s.getEmail(),
                s.getBirthDate(), s.getSchoolClass().getId());
    }
}
