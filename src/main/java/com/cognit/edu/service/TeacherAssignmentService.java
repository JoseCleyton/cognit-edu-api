package com.cognit.edu.service;

import com.cognit.edu.domain.Teacher;
import com.cognit.edu.domain.repository.TeacherRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Resolves which class/subject pairs a logged-in teacher owns, matching the JWT e-mail to the teacher record. */
@Service
@Transactional(readOnly = true)
public class TeacherAssignmentService {

    private final TeacherRepository teacherRepository;

    public TeacherAssignmentService(TeacherRepository teacherRepository) {
        this.teacherRepository = teacherRepository;
    }

    public List<Teacher> assignedTeachers(String email) {
        if (email == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The token has no e-mail; sign in again");
        }
        return teacherRepository.findByEmailIgnoreCase(email).stream()
                .filter(teacher -> teacher.getSchoolClass() != null && teacher.getSpecialization() != null)
                .toList();
    }

    public Teacher findAssignment(String email, UUID classId, UUID subjectId) {
        return assignedTeachers(email).stream()
                .filter(teacher -> teacher.getSchoolClass().getId().equals(classId)
                        && teacher.getSpecialization().getId().equals(subjectId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "The teacher is not assigned to this class and subject"));
    }
}
