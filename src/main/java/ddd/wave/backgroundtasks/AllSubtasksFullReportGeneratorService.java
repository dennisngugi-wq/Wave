package ddd.wave.backgroundtasks;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.SubtaskRepository;

@Service
public class AllSubtasksFullReportGeneratorService {

    @Autowired private SubtaskRepository subtaskRepo;
    @Autowired private ProductivityRepository productivityRepo;

    // --- simple in-memory job store ---
    private static final class JobInfo {
        volatile String status; // PENDING | PROCESSING | DONE | FAILED
        volatile int found; // entries that went into the file
        String errorMessage;
        File resultFile;
        LocalDate startDate;
        LocalDate endDate;
        List<Long> subtaskIds;
        java.util.Set<Long> projects;
        LocalDateTime createdAt = LocalDateTime.now();
        LocalDateTime completedAt;
    }
    private final Map<String, JobInfo> jobs = new ConcurrentHashMap<>();

    public String startBulkSubtaskReport(List<Long> subtaskIds, LocalDate startDate, LocalDate endDate, java.util.Set<Long> projects) {
        String jobId = UUID.randomUUID().toString();
        JobInfo info = new JobInfo();
        info.status = "PENDING";
        info.startDate = startDate;
        info.endDate = endDate;
        info.subtaskIds = new ArrayList<>(subtaskIds);
        info.projects = projects;
        jobs.put(jobId, info);

        // fire & forget
        generateAsync(jobId);
        return jobId;
    }

    public Map<String, Object> getStatus(String jobId) {
        JobInfo info = jobs.get(jobId);
        if (info == null) {
            return Map.of("status", "NOT_FOUND");
        }
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", info.status);
        if ("DONE".equals(info.status)) resp.put("empty", info.found == 0);
        if (info.errorMessage != null) resp.put("errorMessage", info.errorMessage);
        return resp;
    }

    public void streamResult(String jobId, HttpServletResponse response) {
        streamResult(jobId, "xlsx", response);
    }

    /** Sends the finished report as Excel ("xlsx") or PDF ("pdf"). */
    public void streamResult(String jobId, String format, HttpServletResponse response) {
        JobInfo info = jobs.get(jobId);
        if (info == null || !"DONE".equals(info.status) || info.resultFile == null || !info.resultFile.exists()) {
            try {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Report not ready or missing");
            } catch (IOException ignored) {}
            return;
        }
        try {
            ddd.wave.util.ReportDownloads.stream(info.resultFile, "bulk-subtasks-full-report-" + jobId, "Bulk Subtasks Full Report", format, response);
        } catch (IOException e) {
            try { response.sendError(500, "Failed to build the report file: " + e.getMessage()); } catch (IOException ignored) {}
        }
    }

    // -------- internals --------

    @Async
    @Transactional(readOnly = true)
    protected void generateAsync(String jobId) {
        JobInfo job = jobs.get(jobId);
        if (job == null) return;

        job.status = "PROCESSING";

        File tempFile = null;
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) { // streaming
            Sheet sheet = workbook.createSheet("Detailed Productivity");
            int rowIdx = 0;

            // Header
            Row header = sheet.createRow(rowIdx++);
            header.createCell(0).setCellValue("Project ID");
            header.createCell(1).setCellValue("Project Name");
            header.createCell(2).setCellValue("Task Name");
            header.createCell(3).setCellValue("Subtask Name");
            header.createCell(4).setCellValue("Staff ID");
            header.createCell(5).setCellValue("Employee Name");
            header.createCell(6).setCellValue("Supervisor Name(s)");
            header.createCell(7).setCellValue("Date");
            header.createCell(8).setCellValue("Start Time");
            header.createCell(9).setCellValue("End Time");
            header.createCell(10).setCellValue("Expected Target (Units/Hour)");
            header.createCell(11).setCellValue("Total Units Completed");
            header.createCell(12).setCellValue("Total Duration (Hours)");
            header.createCell(13).setCellValue("Average Units/Hour Attained");
            header.createCell(14).setCellValue("Percentage Variance");
            header.createCell(15).setCellValue("Remark Notes");
            header.createCell(16).setCellValue("Breaks");
            header.createCell(17).setCellValue("Entry Type");
			header.createCell(18).setCellValue("Typing Practice");
			header.createCell(19).setCellValue("Night Shift");
			header.createCell(20).setCellValue("Late Entry");
			header.createCell(21).setCellValue("Late Reason");

            // Reusable helpers
            java.util.function.Function<List<String>, String> firstStr =
                l -> (l != null && !l.isEmpty()) ? l.get(0) : null;

            // Iterate selected subtasks and append rows
            for (Long subtaskId : job.subtaskIds) {
                // Eager fetch employees (same method you used in single-subtask service)
                Subtask subtask = subtaskRepo.findByIdWithEmployees(subtaskId)
                        .orElseThrow(() -> new RuntimeException("Subtask not found: " + subtaskId));

                String taskName0   = firstStr.apply(subtask.getTaskNames());

                // join all supervisors for this subtask
                Set<String> supNames = new LinkedHashSet<>();
                for (Supervisor s : subtask.getSupervisors()) supNames.add(s.getFullName());
                String joinedSupervisorNames = String.join(", ", supNames);

                for (Employee employee : ReportPeople.of(productivityRepo, subtask, job.startDate, job.endDate, job.projects)) {
                    // Pull productivity for THIS employee + THIS (affected) subtask within date range
                    List<Productivity> records =
                        ReportPeople.entries(productivityRepo, employee, subtask, job.startDate, job.endDate, job.projects);
                    job.found += records.size();

                    // Sort to make variance meaningful (by date then startTime)
                    records.sort(Comparator
                        .comparing(Productivity::getDate)
                        .thenComparing(Productivity::getStartTime, Comparator.nullsLast(Comparator.naturalOrder())));

                    double prevUnitsPerHour = 0.0;

                    for (Productivity p : records) {
                        String[] project = ReportProjects.of(subtask, java.util.List.of(p));
                        Row row = sheet.createRow(rowIdx++);

                        // duration in hours (allow fractional)
                        long minutes = p.workedMinutes();
                        double hours = Math.max(minutes / 60.0, 0.000001); // avoid div/0

                        Subtask realSubtask = p.getSubtask(); // authoritative names if they differ
                        String taskName   = firstStr.apply(realSubtask.getTaskNames());
                        String subName    = realSubtask.getSubtaskName();
                        Integer tp = realSubtask.getTargetProductivity();
                        double expected = tp != null ? tp.doubleValue() : 0.0;

                        double unitsPerHour = p.getUnitsCompleted() / hours;
                        double variancePct  = (prevUnitsPerHour != 0.0)
                                ? ((unitsPerHour - prevUnitsPerHour) / prevUnitsPerHour) * 100.0
                                : 0.0;
                        prevUnitsPerHour = unitsPerHour;

                        row.createCell(0).setCellValue(project[0]);
                        row.createCell(1).setCellValue(project[1]);
                        row.createCell(2).setCellValue(nz(taskName != null ? taskName : taskName0));
                        row.createCell(3).setCellValue(nz(subName));
                        row.createCell(4).setCellValue(nz(employee.getUsername()));
                        row.createCell(5).setCellValue(nz(employee.getFullName()));
                        row.createCell(6).setCellValue(nz(joinedSupervisorNames));
                        row.createCell(7).setCellValue(p.getDate() != null ? p.getDate().toString() : "");
                        row.createCell(8).setCellValue(p.getStartTime() != null ? p.getStartTime().toString() : "");
                        row.createCell(9).setCellValue(p.getEndTime() != null ? p.getEndTime().toString() : "");
                        row.createCell(10).setCellValue(expected);
                        row.createCell(11).setCellValue(p.getUnitsCompleted());
                        row.createCell(12).setCellValue(hours);
                        row.createCell(13).setCellValue(round2(unitsPerHour));
                        row.createCell(14).setCellValue(round2(variancePct));
                        row.createCell(15).setCellValue(nz(p.getNotes()));
                        row.createCell(16).setCellValue(p.getBreaksShown());
                        row.createCell(17).setCellValue(p.getEntryType());
				row.createCell(18).setCellValue(p.getTypingPracticeText());
				row.createCell(19).setCellValue(p.isNightShift() ? "Yes" : "No");
				row.createCell(20).setCellValue(p.isLate() ? "Yes (" + p.getDaysLate() + (p.getDaysLate() == 1 ? " day" : " days") + ")" : "No");
				row.createCell(21).setCellValue(p.getLateReason() == null ? "" : p.getLateReason());
                    }
                }
            }

            // Persist workbook
            tempFile = File.createTempFile("bulk-subtasks-full-report-" + jobId + "-", ".xlsx");
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                workbook.write(fos);
            }
            workbook.dispose();

            job.resultFile = tempFile;
            job.status = "DONE";
            job.completedAt = LocalDateTime.now();

        } catch (Exception e) {
            job.status = "FAILED";
            job.errorMessage = e.getMessage();
            // attempt cleanup
            if (tempFile != null) try { tempFile.delete(); } catch (Exception ignored) {}
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }
    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }
}
