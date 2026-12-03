package com.cognit.edu.service;

/** Grade rules derived from the school's minimum average (defaults to 6 when no academic year is active). */
public final class AcademicRules {

    public static final double DEFAULT_MIN_AVERAGE = 6.0;
    private static final double RECOVERY_BAND = 2.0;
    private static final double HIGH_RISK_BAND = 1.0;

    private AcademicRules() {
    }

    public static String status(double average, double minAverage) {
        if (average >= minAverage) {
            return "APROVADO";
        }
        return average >= minAverage - RECOVERY_BAND ? "RECUPERACAO" : "REPROVADO";
    }

    /** With a minimum of 6 this keeps the historical cut-offs: critical below 4, high below 5, moderate below 6. */
    public static String riskLevel(double average, double minAverage) {
        if (average < minAverage - RECOVERY_BAND) {
            return "CRITICO";
        }
        return average < minAverage - HIGH_RISK_BAND ? "ALTO" : "MODERADO";
    }
}
