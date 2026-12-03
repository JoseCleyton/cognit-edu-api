package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.ExamDtos.AnswerGrid;
import com.cognit.edu.domain.dto.ExamDtos.CreateExamRequest;
import com.cognit.edu.domain.dto.ExamDtos.ExamPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamResponse;
import com.cognit.edu.domain.dto.ExamDtos.ExamSummary;
import com.cognit.edu.domain.dto.ExamDtos.SaveAnswersRequest;
import com.cognit.edu.service.ExamService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/exams")
@PreAuthorize("hasRole('PROFESSOR')")
public class ExamController {

    private final ExamService service;

    public ExamController(ExamService service) {
        this.service = service;
    }

    @GetMapping
    public List<ExamSummary> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam("classId") UUID classId,
            @RequestParam("subjectId") UUID subjectId) {
        return service.list(email(jwt), classId, subjectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExamResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateExamRequest request) {
        return service.create(email(jwt), request);
    }

    @GetMapping("/{id}")
    public ExamResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") UUID id) {
        return service.get(email(jwt), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") UUID id) {
        service.delete(email(jwt), id);
    }

    @GetMapping("/{id}/answers")
    public AnswerGrid answers(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") UUID id) {
        return service.answers(email(jwt), id);
    }

    @PutMapping("/{id}/answers")
    public AnswerGrid saveAnswers(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("id") UUID id, @Valid @RequestBody SaveAnswersRequest request) {
        return service.saveAnswers(email(jwt), id, request);
    }

    @GetMapping("/{id}/performance")
    public ExamPerformance performance(@AuthenticationPrincipal Jwt jwt, @PathVariable("id") UUID id) {
        return service.performance(email(jwt), id);
    }

    private static String email(Jwt jwt) {
        return jwt.getClaimAsString("email");
    }
}
