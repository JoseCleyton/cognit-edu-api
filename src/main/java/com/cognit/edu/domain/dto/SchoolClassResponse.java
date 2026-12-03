package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.SchoolClass;
import java.util.UUID;

public record SchoolClassResponse(UUID id, String name, int academicYear, UUID schoolId, String schoolName) {

    public static SchoolClassResponse from(SchoolClass c) {
        return new SchoolClassResponse(
                c.getId(), c.getName(), c.getAcademicYear(), c.getSchool().getId(), c.getSchool().getName());
    }
}
