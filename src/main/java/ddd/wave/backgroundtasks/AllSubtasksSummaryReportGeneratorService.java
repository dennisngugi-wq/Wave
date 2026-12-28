package ddd.wave.backgroundtasks;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
public class AllSubtasksSummaryReportGeneratorService {

	@Autowired
	private SubtaskRepository subtaskRepo;
	@Autowired
	private ProductivityRepository productivityRepo;

	// --- in-memory job registry (same pattern as your full report bulk service)
	// ---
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

	/** Start async bulk summary job; returns jobId */
	public String startBulkSummaryReport(List<Long> subtaskIds, LocalDate startDate, LocalDate endDate, java.util.Set<Long> projects) {
		String jobId = UUID.randomUUID().toString();
		JobInfo info = new JobInfo();
		info.status = "PENDING";
		info.startDate = startDate;
		info.endDate = endDate;
		info.subtaskIds = new ArrayList<>(subtaskIds);
		info.projects = projects;
		jobs.put(jobId, info);

		generateAsync(jobId);
		return jobId;
	}

	/** Polling status */
	public Map<String, Object> getStatus(String jobId) {
		JobInfo info = jobs.get(jobId);
		if (info == null)
			return Map.of("status", "NOT_FOUND");
		Map<String, Object> resp = new LinkedHashMap<>();
		resp.put("status", info.status);
		if ("DONE".equals(info.status)) resp.put("empty", info.found == 0);
		if (info.errorMessage != null)
			resp.put("errorMessage", info.errorMessage);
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
			} catch (IOException ignored) {
			}
			return;
		}
		try {
			ddd.wave.util.ReportDownloads.stream(info.resultFile, "bulk-subtasks-summary-report-" + jobId,
					"Bulk Subtasks Summary Report", format, response);
		} catch (IOException e) {
			try {
				response.sendError(500, "Failed to build the report file: " + e.getMessage());
			} catch (IOException ignored) {
			}
		}
	}

	// -------- internals --------

	@Async
	@Transactional(readOnly = true)
	protected void generateAsync(String jobId) {
		JobInfo job = jobs.get(jobId);
		if (job == null)
			return;

		job.status = "PROCESSING";
		File tempFile = null;

		try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
			Sheet sheet = workbook.createSheet("Subtask Summary");
			int rowIdx = 0;

			// Header (mirrors your single-subtask summary headers)
			Row header = sheet.createRow(rowIdx++);
			header.createCell(0).setCellValue("Project ID");
			header.createCell(1).setCellValue("Project Name");
			header.createCell(2).setCellValue("Task Name");
			header.createCell(3).setCellValue("Subtask Name");
			header.createCell(4).setCellValue("Staff ID");
			header.createCell(5).setCellValue("Employee Name");
			header.createCell(6).setCellValue("Supervisors");
			header.createCell(7).setCellValue("Report Start Date");
			header.createCell(8).setCellValue("Report End Date");
			header.createCell(9).setCellValue("Expected Target (units)");
			header.createCell(10).setCellValue("Units Completed");
			header.createCell(11).setCellValue("Total Duration (Hours)");
			header.createCell(12).setCellValue("Days Attended");
			header.createCell(13).setCellValue("Performance Percentage");
			header.createCell(14).setCellValue("Average Units/Hour");
			header.createCell(15).setCellValue("Avg Daily Time (Hours)");
			header.createCell(16).setCellValue("Remark Notes");

			java.util.function.Function<List<String>, String> firstStr = l -> (l != null && !l.isEmpty()) ? l.get(0)
					: null;

			LocalDate start = job.startDate;
			LocalDate end = job.endDate;

			for (Long subtaskId : job.subtaskIds) {
				// fetch subtask + employees
				Subtask subtask = subtaskRepo.findByIdWithEmployees(subtaskId)
						.orElseThrow(() -> new RuntimeException("Subtask not found: " + subtaskId));

				String taskName = firstStr.apply(subtask.getTaskNames());

				// supervisors
				Set<String> supNames = new LinkedHashSet<>();
				for (Supervisor s : subtask.getSupervisors())
					supNames.add(s.getFullName());
				String joinedSupervisorNames = String.join(", ", supNames);

				int hourlyTarget = subtask.getTargetProductivity(); // primitive int in your model

				for (Employee employee : ReportPeople.of(productivityRepo, subtask, start, end, job.projects)) {

					// don't delete this comment we can later turn the following line on if summary
					// should not include downtime tasks
//					List<Productivity> records = productivityRepo.findByEmployeeIdAndSubtaskIdAndDateBetween(
//							employee.getId(), subtask.getId(), start, end);

					List<Productivity> records = ReportPeople.entries(productivityRepo, employee, subtask, start, end, job.projects);

					job.found += records.size();

					long totalUnits = records.stream().mapToLong(Productivity::getUnitsCompleted).sum();

					long totalDurationHours = records.stream().map(Productivity::getDuration)
							.filter(d -> d != null && !d.isNegative() && !d.isZero())
							.mapToLong(java.time.Duration::toHours).sum();

					int daysAttended = (int) records.stream().map(Productivity::getDate).filter(Objects::nonNull)
							.distinct().count();

					String[] project = ReportProjects.of(subtask, records);
					Row row = sheet.createRow(rowIdx++);

					if (daysAttended < 1) {
						// Absent row
						row.createCell(0).setCellValue(project[0]);
						row.createCell(1).setCellValue(project[1]);
						row.createCell(2).setCellValue(nz(taskName));
						row.createCell(3).setCellValue(nz(subtask.getSubtaskName()));
						row.createCell(4).setCellValue(employee.getUsername()); // you used getId in summary
						row.createCell(5).setCellValue(nz(employee.getFullName()));
						row.createCell(6).setCellValue(nz(joinedSupervisorNames));
						row.createCell(7).setCellValue(start.toString());
						row.createCell(8).setCellValue(end.toString());
						row.createCell(9).setCellValue(0);
						row.createCell(10).setCellValue(totalUnits);
						row.createCell(11).setCellValue(totalDurationHours);
						row.createCell(12).setCellValue(daysAttended);
						row.createCell(13).setCellValue("0.00%");
						row.createCell(14).setCellValue("0.00");
						row.createCell(15).setCellValue("0.00");
						row.createCell(16).setCellValue("Absent");
						continue;
					}

					double expectedTargetUnits = (double) hourlyTarget * totalDurationHours;
					double performance = expectedTargetUnits <= 0 ? 0.0 : (totalUnits * 100.0) / expectedTargetUnits;
					double averageUnitsPerHour = totalDurationHours <= 0 ? 0.0
							: (double) totalUnits / totalDurationHours;
					double avgDurationPerDayHours = daysAttended == 0 ? 0.0
							: (double) totalDurationHours / daysAttended;

					String remark = (performance < 80) ? "Below Target"
							: (performance >= 100) ? "Excellent" : "Meets Target";

					row.createCell(0).setCellValue(project[0]);
					row.createCell(1).setCellValue(project[1]);
					row.createCell(2).setCellValue(nz(taskName));
					row.createCell(3).setCellValue(nz(subtask.getSubtaskName()));
					row.createCell(4).setCellValue(employee.getUsername());
					row.createCell(5).setCellValue(nz(employee.getFullName()));
					row.createCell(6).setCellValue(nz(joinedSupervisorNames));
					row.createCell(7).setCellValue(start.toString());
					row.createCell(8).setCellValue(end.toString());
					row.createCell(9).setCellValue(round2(expectedTargetUnits));
					row.createCell(10).setCellValue(totalUnits);
					row.createCell(11).setCellValue(totalDurationHours);
					row.createCell(12).setCellValue(daysAttended);
					row.createCell(13).setCellValue(String.format("%.2f%%", performance));
					row.createCell(14).setCellValue(String.format("%.2f", averageUnitsPerHour));
					row.createCell(15).setCellValue(String.format("%.2f", avgDurationPerDayHours));
					row.createCell(16).setCellValue(remark);
				}
			}

			// write file
			tempFile = File.createTempFile("bulk-subtasks-summary-report-" + jobId + "-", ".xlsx");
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
			if (tempFile != null)
				try {
					tempFile.delete();
				} catch (Exception ignored) {
				}
		}
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static double round2(double v) {
		return Math.round(v * 100.0) / 100.0;
	}
}
