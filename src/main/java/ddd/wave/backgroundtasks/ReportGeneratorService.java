package ddd.wave.backgroundtasks;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.ReportJob;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ReportJobRepository;
import ddd.wave.repo.SubtaskRepository;

@Service
public class ReportGeneratorService {

	@Autowired
	private ReportJobRepository jobRepo;

	@Autowired
	private SubtaskRepository subtaskRepo;

	@Autowired
	private ProductivityRepository productivityRepo;

	@Async
	@Transactional
	public void generateReportAsync(Long jobId, java.util.Set<Long> projects) {
		Optional<ReportJob> jobOp = jobRepo.findById(jobId);

		if (jobOp.isPresent()) {
			ReportJob job = jobOp.get();

			try {
				job.setStatus("PROCESSING");
				jobRepo.save(job);

				Subtask subtask = subtaskRepo.findByIdWithEmployees(job.getSubtaskId())
						.orElseThrow(() -> new RuntimeException("Subtask or employee productivity not found"));

				String taskName = subtask.getTaskNames().get(0);
				List<Employee> employees = ReportPeople.of(productivityRepo, subtask, job.getStartDate(), job.getEndDate(), projects);

				Set<Supervisor> supervisors = subtask.getSupervisors();

				Set<String> supervisorNames = new HashSet<String>();
				for (Supervisor s : supervisors) {
					supervisorNames.add(s.getFullName());
				}

				String joinedSupervisorNames = String.join(", ", supervisorNames);

				// Generate temporary file
				File file = File.createTempFile("subtask-summary-report-" + jobId + "-", ".xlsx");

				try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
						FileOutputStream fos = new FileOutputStream(file)) {

					Sheet sheet = workbook.createSheet("Subtask Report");

					int rowIdx = 0;
					Row headerRow = sheet.createRow(rowIdx++);

					headerRow.createCell(0).setCellValue("Project ID");
					headerRow.createCell(1).setCellValue("Project Name");
					headerRow.createCell(2).setCellValue("Task Name");
					headerRow.createCell(3).setCellValue("Subtask Name");
					headerRow.createCell(4).setCellValue("Staff ID");
					headerRow.createCell(5).setCellValue("Employee Name");
					headerRow.createCell(6).setCellValue("Supervisors");
					headerRow.createCell(7).setCellValue("Report Start Date");
					headerRow.createCell(8).setCellValue("Report End Date");
					headerRow.createCell(9).setCellValue("Expected Target (units)");
					headerRow.createCell(10).setCellValue("Units Completed");
					headerRow.createCell(11).setCellValue("Total Duration (Hours)");
					headerRow.createCell(12).setCellValue("Days Attended");
					headerRow.createCell(13).setCellValue("Performance Percentage");
					headerRow.createCell(14).setCellValue("Average Units/Hour");
					headerRow.createCell(15).setCellValue("Avg Daily Time (Hours)");
					headerRow.createCell(16).setCellValue("Remark Notes");

					LocalDate start = job.getStartDate();
					LocalDate end = job.getEndDate();

					for (Employee employee : employees) {
						
						//don't delete this comment we can later turn the following line on if summary should not include downtime tasks
//						List<Productivity> records = productivityRepo.findByEmployeeIdAndSubtaskIdAndDateBetween(
//								employee.getId(), subtask.getId(), start, end);

						List<Productivity> records = ReportPeople.entries(productivityRepo, employee, subtask, start, end, projects);
						// Sum actual output
						long totalUnits = records.stream().mapToLong(Productivity::getUnitsCompleted).sum();

						// Sum worked minutes from the stored Duration (null-safe)
						long totalDurationHours = records.stream().map(Productivity::getDuration)
								.filter(d -> d != null && !d.isNegative() && !d.isZero())
								.mapToLong(java.time.Duration::toHours).sum();

						// Unique attendance days using the 'date' field
						int daysAttended = (int) records.stream().map(Productivity::getDate).filter(d -> d != null)
								.distinct().count();

						String[] project = ReportProjects.of(subtask, records);
						Row row = sheet.createRow(rowIdx++);
						if (daysAttended < 1) {
							row.createCell(0).setCellValue(project[0]);
							row.createCell(1).setCellValue(project[1]);
							row.createCell(2).setCellValue(taskName);
							row.createCell(3).setCellValue(subtask.getSubtaskName());
							row.createCell(4).setCellValue(employee.getUsername());
							row.createCell(5).setCellValue(employee.getFullName());
							row.createCell(6).setCellValue(joinedSupervisorNames);
							row.createCell(7).setCellValue(start.toString());
							row.createCell(8).setCellValue(end.toString());
							row.createCell(9).setCellValue(0);
							row.createCell(10).setCellValue(totalUnits);
							row.createCell(11).setCellValue(totalDurationHours);
							row.createCell(12).setCellValue(daysAttended);
							row.createCell(13).setCellValue(0);
							row.createCell(14).setCellValue(0);
							row.createCell(15).setCellValue(0);
							row.createCell(16).setCellValue("Absent");
							continue;
						}

						// Target is UNITS PER HOUR
						int hourlyTarget = subtask.getTargetProductivity();

						double expectedTargetUnits = hourlyTarget * totalDurationHours;

						double performance = expectedTargetUnits <= 0 ? 0 : (totalUnits * 100.0) / expectedTargetUnits;

						double averageUnitsPerHour = totalDurationHours <= 0 ? 0 : totalUnits / totalDurationHours;

						double avgDurationPerDayHours = daysAttended == 0 ? 0
								: (double) totalDurationHours / daysAttended;

						String remark = (performance < 80) ? "Below Target"
								: (performance >= 100) ? "Excellent" : "Meets Target";

						row.createCell(0).setCellValue(project[0]);
						row.createCell(1).setCellValue(project[1]);
						row.createCell(2).setCellValue(taskName);
						row.createCell(3).setCellValue(subtask.getSubtaskName());
						row.createCell(4).setCellValue(employee.getUsername());
						row.createCell(5).setCellValue(employee.getFullName());
						row.createCell(6).setCellValue(joinedSupervisorNames);
						row.createCell(7).setCellValue(start.toString());
						row.createCell(8).setCellValue(end.toString());
						row.createCell(9).setCellValue(expectedTargetUnits);
						row.createCell(10).setCellValue(totalUnits);
						row.createCell(11).setCellValue(totalDurationHours);
						row.createCell(12).setCellValue(daysAttended);
						row.createCell(13).setCellValue(String.format("%.2f%%", performance));
						row.createCell(14).setCellValue(String.format("%.2f", averageUnitsPerHour));
						row.createCell(15).setCellValue(String.format("%.2f", avgDurationPerDayHours));
						row.createCell(16).setCellValue(remark);
					}

					workbook.write(fos);
					workbook.dispose();
				}

				job.setFilePath(file.getAbsolutePath());
				job.setStatus("DONE");
				job.setCompletedAt(LocalDateTime.now());

			} catch (Exception e) {
				e.printStackTrace();
				job.setStatus("FAILED");
				job.setErrorMessage(e.getMessage());
			}

			jobRepo.save(job);
		}
	}
}
