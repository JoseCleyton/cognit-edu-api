package com.cognit.edu.service;

import com.cognit.edu.domain.AttendanceRecord;
import com.cognit.edu.domain.AttendanceSession;
import com.cognit.edu.domain.Student;
import com.cognit.edu.domain.Teacher;
import com.cognit.edu.domain.dto.AttendanceDtos.Assignment;
import com.cognit.edu.domain.dto.AttendanceDtos.AttendanceSheet;
import com.cognit.edu.domain.dto.AttendanceDtos.MyClassesResponse;
import com.cognit.edu.domain.dto.AttendanceDtos.SaveAttendanceRequest;
import com.cognit.edu.domain.dto.AttendanceDtos.StudentAttendance;
import com.cognit.edu.domain.repository.AttendanceSessionRepository;
import com.cognit.edu.domain.repository.StudentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class AttendanceService {

    public static final int MAX_LESSONS = 12;

    private final TeacherAssignmentService assignments;
    private final StudentRepository studentRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final SchoolCalendarService calendarService;
    private final Clock clock;

    public AttendanceService(
            TeacherAssignmentService assignments,
            StudentRepository studentRepository,
            AttendanceSessionRepository sessionRepository,
            SchoolCalendarService calendarService,
            Clock clock) {
        this.assignments = assignments;
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.calendarService = calendarService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MyClassesResponse myClasses(String email) {
        List<Assignment> assignments = assignedTeachers(email).stream()
                .map(teacher -> new Assignment(
                        teacher.getSchoolClass().getId(),
                        teacher.getSchoolClass().getName(),
                        teacher.getSchoolClass().getAcademicYear(),
                        teacher.getSpecialization().getId(),
                        teacher.getSpecialization().getName(),
                        teacher.getSchool().getId(),
                        teacher.getSchool().getName()))
                .sorted(Comparator.comparing(Assignment::schoolName)
                        .thenComparing(Assignment::className)
                        .thenComparing(Assignment::subjectName))
                .toList();
        return new MyClassesResponse(LocalDate.now(clock), MAX_LESSONS, assignments);
    }

    public AttendanceSheet sheet(String email, UUID classId, UUID subjectId, LocalDate date, int lessonNumber) {
        Teacher teacher = findAssignment(email, classId, subjectId);
        validateLesson(lessonNumber);
        Optional<String> reason = calendarService.nonSchoolReason(teacher.getSchool().getId(), date);
        Optional<AttendanceSession> session = sessionRepository
                .findBySchoolClassIdAndSubjectIdAndSessionDateAndLessonNumber(classId, subjectId, date, lessonNumber);

        Map<UUID, Boolean> presence = new HashMap<>();
        session.ifPresent(s -> s.getRecords().forEach(r -> presence.put(r.getStudent().getId(), r.isPresent())));

        List<StudentAttendance> students = studentRepository.findBySchoolClassId(classId).stream()
                .sorted(Comparator.comparing(Student::getName, String.CASE_INSENSITIVE_ORDER))
                .map(student -> new StudentAttendance(
                        student.getId(), student.getName(), student.getRegistrationNumber(),
                        presence.getOrDefault(student.getId(), false)))
                .toList();
        return new AttendanceSheet(
                classId, subjectId, date, lessonNumber,
                session.isPresent(), reason.isEmpty(), reason.orElse(null), students);
    }

    public AttendanceSheet save(String email, SaveAttendanceRequest request) {
        Teacher teacher = findAssignment(email, request.classId(), request.subjectId());
        validateLesson(request.lessonNumber());
        if (!request.date().equals(LocalDate.now(clock))) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "Attendance can only be recorded for the current day");
        }
        if (calendarService.nonSchoolReason(teacher.getSchool().getId(), request.date()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The selected day is not a school day");
        }

        List<Student> students = studentRepository.findBySchoolClassId(request.classId());
        Set<UUID> classStudentIds = new HashSet<>();
        students.forEach(student -> classStudentIds.add(student.getId()));
        Set<UUID> presentIds = new HashSet<>(request.presentStudentIds());
        if (!classStudentIds.containsAll(presentIds)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Student does not belong to the class");
        }

        AttendanceSession session = sessionRepository
                .findBySchoolClassIdAndSubjectIdAndSessionDateAndLessonNumber(
                        request.classId(), request.subjectId(), request.date(), request.lessonNumber())
                .orElseGet(() -> {
                    AttendanceSession created = new AttendanceSession();
                    created.setSchoolClass(teacher.getSchoolClass());
                    created.setSubject(teacher.getSpecialization());
                    created.setSessionDate(request.date());
                    created.setLessonNumber(request.lessonNumber());
                    return created;
                });
        session.setTeacher(teacher);
        session.setRecordedAt(Instant.now(clock));

        Map<UUID, AttendanceRecord> existing = new HashMap<>();
        session.getRecords().forEach(record -> existing.put(record.getStudent().getId(), record));
        for (Student student : students) {
            AttendanceRecord record = existing.get(student.getId());
            if (record == null) {
                record = new AttendanceRecord();
                record.setSession(session);
                record.setStudent(student);
                session.getRecords().add(record);
            }
            record.setPresent(presentIds.contains(student.getId()));
        }
        sessionRepository.save(session);
        return sheet(email, request.classId(), request.subjectId(), request.date(), request.lessonNumber());
    }

    private List<Teacher> assignedTeachers(String email) {
        return assignments.assignedTeachers(email);
    }

    private Teacher findAssignment(String email, UUID classId, UUID subjectId) {
        return assignments.findAssignment(email, classId, subjectId);
    }

    private static void validateLesson(int lessonNumber) {
        if (lessonNumber < 1 || lessonNumber > MAX_LESSONS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid lesson number");
        }
    }
}
