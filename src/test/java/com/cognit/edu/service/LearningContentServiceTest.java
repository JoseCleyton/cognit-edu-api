package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class LearningContentServiceTest {

    @Test
    void derivesGradeYearFromBnccCode() {
        assertEquals(6, LearningContentService.gradeYearOf("EF06MA07"));
        assertEquals(9, LearningContentService.gradeYearOf("EF09MA09"));
        assertEquals(15, LearningContentService.gradeYearOf("EF15LP01"));
    }

    @Test
    void rejectsCodesOutsideEnsinoFundamental() {
        assertNull(LearningContentService.gradeYearOf("EM13MAT101"));
        assertNull(LearningContentService.gradeYearOf("lixo"));
        assertNull(LearningContentService.gradeYearOf(null));
    }
}
