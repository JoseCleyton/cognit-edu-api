package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.Teacher;
import java.util.UUID;

public record TeacherResponse(
        UUID id,
        String name,
        String address,
        String phone,
        String email,
        UUID schoolId,
        String schoolName,
        UUID schoolClassId,
        String schoolClassName,
        UUID subjectId,
        String subjectName) {

    public static TeacherResponse from(Teacher t) {
        var c = t.getSchoolClass();
        var s = t.getSpecialization();
        return new TeacherResponse(
                t.getId(), t.getName(), t.getAddress(), t.getPhone(), t.getEmail(),
                t.getSchool().getId(), t.getSchool().getName(),
                c == null ? null : c.getId(), c == null ? null : c.getName(),
                s == null ? null : s.getId(), s == null ? null : s.getName());
    }
}
