package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.Subject;
import java.util.UUID;

public record SubjectResponse(UUID id, String name, UUID schoolId, String schoolName) {

    public static SubjectResponse from(Subject s) {
        return new SubjectResponse(s.getId(), s.getName(), s.getSchool().getId(), s.getSchool().getName());
    }
}
