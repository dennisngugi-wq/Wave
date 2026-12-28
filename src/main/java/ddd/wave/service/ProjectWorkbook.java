package ddd.wave.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import ddd.wave.controller.ProjectPageController.Person;
import ddd.wave.controller.ProjectPageController.TaskRow;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectAttachment;
import ddd.wave.entity.ProjectComment;
import ddd.wave.entity.ProjectForecast;
import ddd.wave.entity.ProjectInfo;
import ddd.wave.entity.ProjectRevenue;
import ddd.wave.entity.StatusChange;
import ddd.wave.entity.Subtask;
import ddd.wave.util.ReportDownloads;

/** Everything on a project's page as one Excel file, a sheet per section. */
public final class ProjectWorkbook {

	private ProjectWorkbook() {
	}

	@SuppressWarnings("unchecked")
	public static byte[] build(Map<String, Object> page, List<Productivity> entries) throws IOException {
		Project p = (Project) page.get("p");
		ProjectInfo info = (ProjectInfo) page.get("info");
		List<TaskRow> tasks = (List<TaskRow>) page.get("rows");
		Map<Long, String> taskNames = new LinkedHashMap<>();
		tasks.forEach(t -> taskNames.put(t.id(), t.name()));
		try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Sheet s = sheet(wb, "Summary", "Field", "Value");
			add(s, "Project", p.getProjectName());
			add(s, "Project ID", p.getProjectCode() != null && p.getProjectCode().startsWith("P-") ? "-" : p.getProjectCode());
			add(s, "Status", p.isEnabled() ? p.getSubTaskStatus() : "Disabled");
			add(s, "Client", p.getClient() == null ? "" : p.getClient().getClientName());
			add(s, "Office", p.getOffice());
			add(s, "Service line", p.getServiceLine());
			add(s, "Project manager", page.get("managers"));
			add(s, "Supervisor", page.get("supervisors"));
			add(s, "Start date", info == null ? null : info.getStartDate());
			add(s, "End date", info == null ? null : info.getEndDate());
			add(s, "Created by", info == null ? null : info.getCreatedBy());
			add(s, "Description", p.getDescription());
			add(s, "Wiki", info == null ? null : info.getWiki());

			s = sheet(wb, "Tasks", "Order", "Task", "Status", "Start", "End", "Unit", "Volume forecast", "Volume actual",
					"Hours forecast", "Hours actual", "% complete");
			for (TaskRow t : tasks) {
				add(s, t.sortOrder(), t.name(), t.enabled() ? "Active" : "Disabled", t.start(), t.end(), t.unit(),
						t.volumeForecast(), t.volumeActual(), t.hoursForecast(), round(t.hoursActual()), t.pct());
			}

			s = sheet(wb, "Subtasks", "Subtask", "Unit", "Target per hour");
			for (Subtask st : (List<Subtask>) page.get("subtaskList")) {
				add(s, st.getSubtaskName(), st.getUnitType(), st.getTargetProductivity());
			}

			s = sheet(wb, "Earnings", "Measure", "Value");
			add(s, "Pricing model", info == null ? null : info.getPricingModel());
			add(s, "Currency", info == null ? null : info.getCurrency());
			add(s, "Rate per unit", info == null ? null : info.getRatePerUnit());
			add(s, "Rate per hour", info == null ? null : info.getRatePerHour());
			add(s, "Units completed", page.get("totalUnits"));
			add(s, "Hours logged", round((Double) page.get("totalHours")));
			add(s, "Earned from units", page.get("earnedByUnit"));
			add(s, "Earned from hours", page.get("earnedByHour"));
			add(s, "Other fixed revenue", page.get("fixedTotal"));
			add(s, "Total earned", page.get("earnedTotal"));
			add(s, "Invoiced so far", page.get("invoicedTotal"));
			add(s, "Left to invoice", ((BigDecimal) page.get("earnedTotal")).subtract((BigDecimal) page.get("invoicedTotal")));

			revenue(wb, "Fixed revenue", (List<ProjectRevenue>) page.get("fixedList"));
			revenue(wb, "Invoices", (List<ProjectRevenue>) page.get("invoiceList"));

			s = sheet(wb, "Monthly forecast", "Month", "Hours", "Volume", "Revenue");
			for (ProjectForecast f : (List<ProjectForecast>) page.get("forecastList")) {
				add(s, f.getMonth(), f.getHours(), f.getVolume(), f.getRevenue());
			}

			s = sheet(wb, "People", "Staff ID", "Name", "Email", "Whole project", "Subtasks", "Account");
			for (Person o : (List<Person>) page.get("operators")) {
				add(s, o.staffId(), o.name(), o.email(), o.wholeProject() ? "Yes" : "No", o.subtasks(), o.active() ? "Active" : "Inactive");
			}

			s = sheet(wb, "Time entries", "Date", "Person", "Task", "Subtask", "Start", "End", "Hours", "Units", "Entry type", "Notes");
			for (Productivity e : entries) {
				add(s, e.getDate(), e.getEmployee().getFullName(), taskNames.get(e.getAffectedTaskId()), e.getSubtask().getSubtaskName(),
						e.getStartTime(), e.getEndTime(), e.getDuration() == null ? 0 : round(e.getDuration().toSeconds() / 3600.0),
						e.getUnitsCompleted(), e.getEntryType(), e.getNotes());
			}

			s = sheet(wb, "Status history", "Date", "Item", "Name", "Change", "Reason", "By");
			for (StatusChange c : (List<StatusChange>) page.get("history")) {
				add(s, c.getChangedAt().withNano(0), c.getKind(), c.getTargetName(), c.isEnabled() ? "Enabled" : "Disabled",
						c.getReason(), c.getChangedBy());
			}

			s = sheet(wb, "Comments", "Date", "Author", "Comment");
			for (ProjectComment c : (List<ProjectComment>) page.get("commentList")) {
				add(s, c.getCreatedAt().withNano(0), c.getAuthor(), c.getBody());
			}

			s = sheet(wb, "Attachments", "File", "Size (KB)", "Uploaded", "By");
			for (ProjectAttachment a : (List<ProjectAttachment>) page.get("files")) {
				add(s, a.getFileName(), round(a.getSizeBytes() / 1024.0), a.getUploadedAt().withNano(0), a.getUploadedBy());
			}

			ReportDownloads.applyLook(wb);
			wb.write(out);
			return out.toByteArray();
		}
	}

	private static void revenue(XSSFWorkbook wb, String name, List<ProjectRevenue> list) {
		Sheet s = sheet(wb, name, "Month", "Description", "Amount", "Added by");
		for (ProjectRevenue r : list) add(s, r.getMonth(), r.getLabel(), r.getAmount(), r.getAddedBy());
	}

	private static Sheet sheet(XSSFWorkbook wb, String name, Object... heads) {
		Sheet s = wb.createSheet(name);
		s.createFreezePane(0, 1);
		add(s, heads);
		return s;
	}

	/** Numbers stay numbers so they can be summed; everything else is written as text, never as a formula. */
	private static void add(Sheet s, Object... values) {
		Row row = s.createRow(s.getPhysicalNumberOfRows());
		for (int i = 0; i < values.length; i++) {
			Object v = values[i];
			if (v instanceof Number n) row.createCell(i).setCellValue(n.doubleValue());
			else row.createCell(i).setCellValue(v == null ? "" : v.toString().replace('T', v.toString().matches("\\d{4}-\\d\\d-\\d\\dT.*") ? ' ' : 'T'));
		}
	}

	private static double round(double d) {
		return Math.round(d * 100) / 100.0;
	}
}
