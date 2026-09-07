package ddd.wave.util;
public record EmployeeDashboardRow(
        Long employeeId,
        String employeeLabel,
        long totalUnits,
        long totalDurationHours,     // HOURS
        int daysAttended,
        int hourlyTarget,            // UNITS/HOUR
        double expectedTargetUnits,  // hourlyTarget * totalHours
        double performancePct,       // %
        double avgUnitsPerHour,      // units/hour
        double avgDailyTimeHours,    // hours/day
        String remark
) {}

