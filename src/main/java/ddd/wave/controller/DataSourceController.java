package ddd.wave.controller;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.config.FormErrors;
import ddd.wave.service.DataSourceService;
import ddd.wave.service.GoogleSheets;

/** Admin only (everything under /admin). */
@Controller
public class DataSourceController {

	private static final String PAGE = "redirect:/admin/data-sources";

	private final DataSourceService dataSources;
	private final GoogleSheets google;

	public DataSourceController(DataSourceService dataSources, GoogleSheets google) {
		this.dataSources = dataSources;
		this.google = google;
	}

	@GetMapping("/admin/data-sources")
	public String page(Model model, jakarta.servlet.http.HttpServletRequest request) {
		model.addAttribute("canAddPeople", request.isUserInRole("SUPERADMIN"));
		dataSources.refreshAll(); // reloading the page shows what the sheets hold now
		model.addAttribute("sources", dataSources.all());
		model.addAttribute("account", google.accountEmail());
		return "admin-data-sources";
	}

	@PostMapping("/admin/data-sources")
	public String add(@RequestParam String name, @RequestParam(defaultValue = "") String link,
			@RequestParam(required = false) MultipartFile file, RedirectAttributes ra,
			@RequestParam(defaultValue = "") String kind, jakarta.servlet.http.HttpServletRequest request) throws IOException {
		if (!java.util.List.of("CLIENTS", "TASKS", "PEOPLE").contains(kind)) return FormErrors.back("kind", "Choose what the source holds.");
		if (kind.equals("PEOPLE") && !request.isUserInRole("SUPERADMIN"))
			return FormErrors.back("kind", "Only a Super Admin can add a People source, because it creates accounts.");
		boolean hasFile = file != null && !file.isEmpty();
		if (name.isBlank()) return FormErrors.back("name", "Give the source a name.");
		if (!link.isBlank() && GoogleSheets.sheetId(link) == null)
			return FormErrors.back("link", "Paste a Google Sheets link (https://docs.google.com/spreadsheets/d/...).");
		if (link.isBlank() && !hasFile) return FormErrors.back("link", "Paste a Google Sheets link or choose an Excel file.");
		if (hasFile && !isExcel(file)) return FormErrors.back("file", "Choose an Excel file (.xlsx or .xls).");
		Long id = dataSources.add(name.trim(), link.isBlank() ? null : GoogleSheets.sheetId(link), kind).getId();
		ra.addFlashAttribute("waveNotice", hasFile ? dataSources.refreshFromFile(id, file.getBytes()) : dataSources.refresh(id));
		return next(id);
	}

	@PostMapping("/admin/data-sources/{id}/refresh")
	public String refresh(@PathVariable Long id, RedirectAttributes ra) {
		ra.addFlashAttribute("waveNotice", dataSources.refresh(id));
		return next(id);
	}

	@PostMapping("/admin/data-sources/{id}/link")
	public String changeLink(@PathVariable Long id, @RequestParam(defaultValue = "") String sheetLink, RedirectAttributes ra, jakarta.servlet.http.HttpServletRequest request) {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return FormErrors.back("Only a Super Admin can change a People source.");
		String sheetId = GoogleSheets.sheetId(sheetLink);
		if (sheetId == null) return FormErrors.back("Paste a Google Sheets link (https://docs.google.com/spreadsheets/d/...).");
		ra.addFlashAttribute("waveNotice", "Link saved. " + dataSources.changeLink(id, sheetId));
		return next(id);
	}

	@PostMapping("/admin/data-sources/{id}/upload")
	public String upload(@PathVariable Long id, @RequestParam MultipartFile file, RedirectAttributes ra, jakarta.servlet.http.HttpServletRequest request) throws IOException {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return FormErrors.back("Only a Super Admin can change a People source.");
		if (file.isEmpty() || !isExcel(file)) return FormErrors.back("Choose an Excel file (.xlsx or .xls).");
		ra.addFlashAttribute("waveNotice", dataSources.refreshFromFile(id, file.getBytes()));
		return next(id);
	}

	@PostMapping("/admin/data-sources/{id}/remove")
	public String remove(@PathVariable Long id, RedirectAttributes ra, jakarta.servlet.http.HttpServletRequest request) {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return FormErrors.back("Only a Super Admin can change a People source.");
		dataSources.remove(id);
		ra.addFlashAttribute("waveNotice", "Source removed. What it already brought in stays.");
		return PAGE;
	}

	/** A small example laid out like the standard sources. */
	@GetMapping("/admin/data-sources/sample/{kind}")
	public void sample(@PathVariable String kind, HttpServletResponse response) throws IOException {
		boolean clients = kind.equals("clients"), people = kind.equals("people");
		try (var wb = new XSSFWorkbook()) {
			if (people) {
				tab(wb, "People", IndexedColors.BLUE, new String[][] { { "Staff ID", "Full Name", "Email", "User Type", "Office" },
						{ "EXAMPLE-1", "Example Associate", "associate@example.com", "Associate", "NBO" },
						{ "EXAMPLE-2", "Example Solution Engineer", "engineer@example.com", "Solution Engineer", "NBO" },
						{ "EXAMPLE-3", "Example Manager", "manager@example.com", "Manager", "PNH" },
						{ "EXAMPLE-4", "Example Supervisor", "supervisor@example.com", "Supervisor", "VTE" },
						{ "EXAMPLE-5", "Example Admin", "admin@example.com", "Admin", "NBO" } });
			} else if (clients) {
				tab(wb, "Adaptive Client List", IndexedColors.BLUE, new String[][] { { "Service Lines", "Client ID & Name", "Project ID & Name" },
						{ "SL110 Digitization", "0001 Example Client", "100001 Example Client - Newspaper Digitization" },
						{ "SL170 Data Services", "0001 Example Client", "100002 Example Client - Data Entry" } });
			} else {
				tab(wb, "task_subtask_project_management", IndexedColors.BLACK, new String[][] {
						{ "project_id", "project_code", "project", "location", "project_state", "task_id", "task", "subtask_id", "subtask" },
						{ "1", "100001", "Example Client - Newspaper Digitization", "NBO", "Active", "1", "Production", "1", "Data Entry" },
						{ "1", "100001", "Example Client - Newspaper Digitization", "NBO", "Active", "1", "Production", "2", "QA" } });
				tab(wb, "2. Task & SubTask Classificatio", IndexedColors.BLACK, new String[][] {
						{ "L1: Project Name", "L2: Task Name", "L3: SubTask Name", "Standard classification", "Work State" },
						{ "Client/Project Name", "Training", "New Hire Training", "Planned Shrinkage", "Unavailable" } });
			}
			response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
			response.setHeader("Content-Disposition", "attachment; filename=\"wave-sample-" + (people ? "people" : clients ? "client-list" : "tasks") + ".xlsx\"");
			wb.write(response.getOutputStream());
		}
	}

	private static void tab(XSSFWorkbook wb, String name, IndexedColors head, String[][] rows) {
		var sheet = wb.createSheet(name);
		var style = wb.createCellStyle();
		var font = wb.createFont();
		font.setBold(true);
		font.setColor(IndexedColors.WHITE.getIndex());
		style.setFont(font);
		style.setFillForegroundColor(head.getIndex());
		style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
		for (int r = 0; r < rows.length; r++) {
			var row = sheet.createRow(r);
			for (int i = 0; i < rows[r].length; i++) {
				var cell = row.createCell(i);
				cell.setCellValue(rows[r][i]);
				if (r == 0) cell.setCellStyle(style);
			}
		}
		for (int i = 0; i < rows[0].length; i++) sheet.setColumnWidth(i, 28 * 256);
		sheet.createFreezePane(0, 1);
	}

	/** Client batch upload, opened as a pop-up over the page you are on. */
	@GetMapping("/admin/batch-upload-clients")
	public String batchUpload() {
		return "admin-batch-client-upload";
	}

	@PostMapping("/admin/batch-upload-clients")
	public String batchUpload(@RequestParam MultipartFile batchFile, RedirectAttributes ra) throws IOException {
		if (batchFile.isEmpty() || !isExcel(batchFile)) return FormErrors.back("batchFile", "Choose an Excel file (.xlsx or .xls).");
		ra.addFlashAttribute("waveNotice", dataSources.uploadClientList(batchFile.getBytes()));
		return dataSources.all().stream().filter(x -> x.isWaiting() && x.isPendingPartial()).findFirst()
				.map(x -> next(x.getId())).orElse("redirect:/admin/view-clients");
	}

	/** New data is looked at before it is saved. */
	private String next(Long id) {
		return dataSources.isWaiting(id) ? "redirect:/admin/data-sources/" + id + "/review" : PAGE;
	}

	@GetMapping("/admin/data-sources/{id}/review")
	public String review(@PathVariable Long id, Model model, jakarta.servlet.http.HttpServletRequest request) {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return PAGE;
		var review = dataSources.review(id);
		if (review == null) return PAGE;
		model.addAttribute("source", dataSources.all().stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow());
		model.addAttribute("review", review);
		return "admin-data-review";
	}

	@PostMapping("/admin/data-sources/{id}/commit")
	public String commit(@PathVariable Long id, @RequestParam(defaultValue = "") String changes, RedirectAttributes ra,
			jakarta.servlet.http.HttpServletRequest request) {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return FormErrors.back("Only a Super Admin can save people.");
		ra.addFlashAttribute("waveNotice", dataSources.commit(id, changes));
		return next(id);
	}

	@PostMapping("/admin/data-sources/{id}/discard")
	public String discard(@PathVariable Long id, RedirectAttributes ra, jakarta.servlet.http.HttpServletRequest request) {
		if (dataSources.isPeople(id) && !request.isUserInRole("SUPERADMIN")) return FormErrors.back("Only a Super Admin can discard people.");
		ra.addFlashAttribute("waveNotice", dataSources.discard(id));
		return PAGE;
	}

	private static boolean isExcel(MultipartFile file) {
		String n = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
		return n.endsWith(".xlsx") || n.endsWith(".xls");
	}
}
