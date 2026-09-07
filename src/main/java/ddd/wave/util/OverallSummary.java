package ddd.wave.util;
public record OverallSummary(
        long totalUnits,
        long totalDurationHours,
        long totalBreak,         // reserved
        long totalTarget,        // expected target (rounded to long for display)
        double performancePct,
        int employeesCount,
        int totalAttendanceDays
) {}

