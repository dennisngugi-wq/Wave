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
	public void generateRawDataReportAsync(Long jobId, java.util.Set<Long> projects) {
		Optional<ReportJob> jobOp = jobRepo.findById(jobId);

		if (jobOp.isPresent()) {
			ReportJob job = jobOp.get();

			try {
				job.setStatus("PROCESSING");
				jobRepo.save(job);

				Subtask subtask = subtaskRepo.findByIdWithEmployees(job.getSubtaskId())
						.orElseThrow(() -> new RuntimeException("Subtask not found"));

				File file = File.createTempFile("subtask-full-report-" + jobId + "-", ".xlsx");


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

					header.createCell(0).setCellValue("Project ID");
					header.createCell(1).setCellValue("Project Name");
					header.createCell(2).setCellValue("Task Name");
					header.createCell(3).setCellValue("Subtask Name");
					header.createCell(4).setCellValue("Staff ID");
					header.createCell(5).setCellValue("Employee Name");
					header.createCell(6).setCellValue("Supervisor Name");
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

					for (Employee employee : ReportPeople.of(productivityRepo, subtask, job.getStartDate(), job.getEndDate(), projects)) {

						List<Productivity> records = ReportPeople.entries(productivityRepo, employee, subtask, job.getStartDate(), job.getEndDate(), projects);

						double oldValue = 0;

						for (Productivity p : records) {
							String[] project = ReportProjects.of(subtask, java.util.List.of(p));
							Row row = sheet.createRow(rowIdx++);

							double duration = Math.max(p.workedMinutes(), 1) / 60.0;

							Subtask realSubtask = p.getSubtask();

							row.createCell(0).setCellValue(project[0]);
							row.createCell(1).setCellValue(project[1]);
							row.createCell(2).setCellValue(realSubtask.getTaskNames().get(0));
							row.createCell(3).setCellValue(realSubtask.getSubtaskName());
							row.createCell(4).setCellValue(employee.getUsername());
							row.createCell(5).setCellValue(employee.getFullName());
							row.createCell(6).setCellValue(joinedSupervisorNames);
							row.createCell(7).setCellValue(p.getDate().toString());
							row.createCell(8).setCellValue(p.getStartTime().toString());
							row.createCell(9).setCellValue(p.getEndTime().toString());
							row.createCell(10).setCellValue(realSubtask.getTargetProductivity());
							row.createCell(11).setCellValue(p.getUnitsCompleted());
							row.createCell(12).setCellValue(Math.round(duration * 100) / 100.0);

							double result = (double) p.getUnitsCompleted() / duration;
							String formatted = String.format("%.2f", result);
							row.createCell(13).setCellValue(formatted);

							double pVariance = (oldValue != 0) ? ((result - oldValue) / oldValue) * 100 : 0;

							row.createCell(14).setCellValue(pVariance);
							row.createCell(15).setCellValue(p.getNotes());
							row.createCell(16).setCellValue(p.getBreaksShown());
							row.createCell(17).setCellValue(p.getEntryType());
				row.createCell(18).setCellValue(p.getTypingPracticeText());
				row.createCell(19).setCellValue(p.isNightShift() ? "Yes" : "No");
				row.createCell(20).setCellValue(p.isLate() ? "Yes (" + p.getDaysLate() + (p.getDaysLate() == 1 ? " day" : " days") + ")" : "No");
				row.createCell(21).setCellValue(p.getLateReason() == null ? "" : p.getLateReason());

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
