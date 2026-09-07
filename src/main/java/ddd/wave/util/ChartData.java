package ddd.wave.util;

import java.util.List;

public record ChartData(
        List<String> employeeLabels,
        List<Long> unitsPerEmployee,
        List<Double> performancePerEmployee,
        List<Double> avgUnitsPerHourPerEmployee,
        List<String> dateLabels,
        List<Long> unitsPerDayAllEmployees,
        List<Double> avgDailyTimeHoursPerEmployee
) {}
