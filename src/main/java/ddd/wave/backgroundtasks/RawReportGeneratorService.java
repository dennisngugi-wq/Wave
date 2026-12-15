package ddd.wave.backgroundtasks;

import java.io.File;
import java.io.FileOutputStream;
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
public class RawReportGeneratorService {

	@Autowired
	private ReportJobRepository jobRepo;

	@Autowired
	private SubtaskRepository subtaskRepo;

	@Autowired
	private ProductivityRepository productivityRepo;

	@Async
	@Transactional
	public void generateRawDataReportAsync(Long jobId) {
		Optional<ReportJob> jobOp = jobRepo.findById(jobId);

		if (jobOp.isPresent()) {
			ReportJob job = jobOp.get();

			try {
				job.setStatus("PROCESSING");
				jobRepo.save(job);

				Subtask subtask = subtaskRepo.findByIdWithEmployees(job.getSubtaskId())
						.orElseThrow(() -> new RuntimeException("Subtask not found"));

				File file = File.createTempFile("subtask-full-report-" + jobId + "-", ".xlsx");

				String projectName = subtask.getProjectNames().get(0);

				Set<Supervisor> supervisors = subtask.getSupervisors();

				Set<String> supervisorNames = new HashSet<String>();
				for (Supervisor s : supervisors) {
					supervisorNames.add(s.getFullName());
				}

				String joinedSupervisorNames = String.join(", ", supervisorNames);

				try (SXSSFWorkbook workbook = new SXSSFWorkbook(100);
						FileOutputStream fos = new FileOutputStream(file)) {

					Sheet sheet = workbook.createSheet("Detailed Productivity");

					int rowIdx = 0;
					Row header = sheet.createRow(rowIdx++);

					header.createCell(0).setCellValue("Project Name");
					header.createCell(1).setCellValue("Task Name");
					header.createCell(2).setCellValue("Subtask Name");
					header.createCell(3).setCellValue("Staff ID");
					header.createCell(4).setCellValue("Employee Name");
					header.createCell(5).setCellValue("Supervisor Name");
					header.createCell(6).setCellValue("Date");
					header.createCell(7).setCellValue("Start Time");
					header.createCell(8).setCellValue("End Time");
					header.createCell(9).setCellValue("Expected Target (Units/Hour)");
					header.createCell(10).setCellValue("Total Units Completed");
					header.createCell(11).setCellValue("Total Duration (Hours)");
					header.createCell(12).setCellValue("Average Units/Hour Attained");
					header.createCell(13).setCellValue("Percentage Variance");
					header.createCell(14).setCellValue("Remark Notes");
					header.createCell(15).setCellValue("Breaks");
					header.createCell(16).setCellValue("Entry Type");
			header.createCell(17).setCellValue("Typing Practice");
			header.createCell(18).setCellValue("Night Shift");
			header.createCell(19).setCellValue("Late Entry");
			header.createCell(20).setCellValue("Late Reason");

					for (Employee employee : subtask.getEmployees()) {

						List<Productivity> records = productivityRepo
								.findByEmployeeIdAndAffectedSubtaskIdAndDateBetween(employee.getId(), subtask.getId(),
										job.getStartDate(), job.getEndDate());

						double oldValue = 0;

						for (Productivity p : records) {
							Row row = sheet.createRow(rowIdx++);

							double duration = Math.max(p.workedMinutes(), 1) / 60.0;

							Subtask realSubtask = p.getSubtask();

							row.createCell(0).setCellValue(projectName);
							row.createCell(1).setCellValue(realSubtask.getTaskNames().get(0));
							row.createCell(2).setCellValue(realSubtask.getSubtaskName());
							row.createCell(3).setCellValue(employee.getUsername());
							row.createCell(4).setCellValue(employee.getFullName());
							row.createCell(5).setCellValue(joinedSupervisorNames);
							row.createCell(6).setCellValue(p.getDate().toString());
							row.createCell(7).setCellValue(p.getStartTime().toString());
							row.createCell(8).setCellValue(p.getEndTime().toString());
							row.createCell(9).setCellValue(realSubtask.getTargetProductivity());
							row.createCell(10).setCellValue(p.getUnitsCompleted());
							row.createCell(11).setCellValue(Math.round(duration * 100) / 100.0);

							double result = (double) p.getUnitsCompleted() / duration;
							String formatted = String.format("%.2f", result);
							row.createCell(12).setCellValue(formatted);

							double pVariance = (oldValue != 0) ? ((result - oldValue) / oldValue) * 100 : 0;

							row.createCell(13).setCellValue(pVariance);
							row.createCell(14).setCellValue(p.getNotes());
							row.createCell(15).setCellValue(p.getBreaksShown());
							row.createCell(16).setCellValue(p.getEntryType());
				row.createCell(17).setCellValue(p.getTypingPracticeText());
				row.createCell(18).setCellValue(p.isNightShift() ? "Yes" : "No");
				row.createCell(19).setCellValue(p.isLate() ? "Yes (" + p.getDaysLate() + (p.getDaysLate() == 1 ? " day" : " days") + ")" : "No");
				row.createCell(20).setCellValue(p.getLateReason() == null ? "" : p.getLateReason());

							oldValue = result;
						}
					}

					workbook.write(fos);
					workbook.dispose();
				}

				job.setFilePath(file.getAbsolutePath());
				job.setStatus("DONE");
				job.setCompletedAt(LocalDateTime.now());

			} catch (Exception e) {
				job.setStatus("FAILED");
				job.setErrorMessage(e.getMessage());
				e.printStackTrace();
			}

			jobRepo.save(job);
		}
	}
}
