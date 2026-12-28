package ddd.wave.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import ddd.wave.config.UploadProgress;
import ddd.wave.entity.Client;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.SubtaskNameOption;
import ddd.wave.entity.Task;
import ddd.wave.entity.TaskNameOption;
import ddd.wave.entity.WorkCatalogue;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskNameOptionRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskNameOptionRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.repo.WorkCatalogueRepository;
import ddd.wave.util.Office;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

/**
 * Loads the PMP/PRS workbook as it is exported: the project links sheet becomes clients, projects, tasks and
 * subtasks; the other sheets become the task/subtask name lists and the work catalogue. Safe to run again:
 * what already exists is reused, not duplicated.
 */
@Service
public class PmpImportService {

	private static final String LINKS = "task_subtask_project_management";
	private static final String MASTER = "Task and Subtask";
	private static final String CLIENT_CODE = "PMP-MIGRATION";

	@Autowired private ClientRepository clients;
	@Autowired private ProjectRepository projects;
	@Autowired private TaskRepository tasks;
	@Autowired private SubtaskRepository subtasks;
	@Autowired private TaskNameOptionRepository taskNames;
	@Autowired private SubtaskNameOptionRepository subtaskNames;
	@Autowired private WorkCatalogueRepository catalogue;
	@Value("${default.task.name}") private String defaultTaskName;

	public boolean isPmpWorkbook(MultipartFile file) {
		try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
			return wb.getSheet(LINKS) != null || wb.getSheet(MASTER) != null;
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	/** Everything is saved together or not at all. Returns a sentence saying what was loaded. */
	@Transactional(rollbackFor = Exception.class)
	public String load(MultipartFile file) throws IOException {
		try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
			UploadProgress.set(5);
			Map<String, String> taskList = new LinkedHashMap<>(), subtaskList = new LinkedHashMap<>();

			int rows = loadCatalogue(wb, taskList, subtaskList);
			UploadProgress.set(15);
			int[] made = loadProjects(wb, taskList, subtaskList);
			int names = saveNames(taskList, subtaskList);
			return "PMP workbook loaded. New projects: " + made[0] + ", tasks: " + made[1] + ", subtasks: " + made[2]
					+ ", names added to the lists: " + names + ", catalogue rows: " + rows
					+ (made[3] > 0 ? ". Skipped " + made[3] + " incomplete rows." : ".");
		}
	}

	/** Fills the work catalogue only: no clients, projects, tasks, subtasks or name lists are touched. */
	@Transactional(rollbackFor = Exception.class)
	public int loadCatalogueOnly(MultipartFile file) throws IOException {
		try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
			return loadCatalogue(wb, new LinkedHashMap<>(), new LinkedHashMap<>());
		}
	}

	/** Reloads the work catalogue from the workbook's catalogue tabs, if it has any. Returns how many rows changed. */
	public int refreshCatalogue(Workbook wb) {
		java.util.Set<String> before = catalogueRows();
		if (loadCatalogue(wb, new LinkedHashMap<>(), new LinkedHashMap<>()) == 0) return 0;
		java.util.Set<String> after = catalogueRows();
		java.util.Set<String> changed = new java.util.HashSet<>(after);
		changed.removeAll(before);
		return changed.size() + (int) Math.max(0, before.size() - after.size());
	}

	private java.util.Set<String> catalogueRows() {
		return catalogue.findAll().stream().map(c -> String.join("|", String.valueOf(c.getSource()), c.getTaskName(), c.getSubtaskName(),
				String.valueOf(c.getClassification()), String.valueOf(c.getWorkState()), String.valueOf(c.getDecision())))
				.collect(java.util.stream.Collectors.toSet());
	}

	// ---- reading ----

	/** Rows under the header row that has the given column; each row as column title -> text. */
	private static List<Map<String, String>> table(Workbook wb, String sheetName, String mustHave) {
		Sheet sheet = wb.getSheet(sheetName);
		List<Map<String, String>> out = new ArrayList<>();
		if (sheet == null) return out;
		DataFormatter text = new DataFormatter(Locale.ROOT);
		Map<Integer, String> head = null;
		for (Row row : sheet) {
			Map<Integer, String> cells = new LinkedHashMap<>();
			row.forEach(c -> {
				String v;
				if (c.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) v = "";
				else if (c.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
						&& !org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(c))
					v = java.math.BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString(); // 123000000, not 1.23E+08
				else v = text.formatCellValue(c).trim();
				if (!v.isEmpty()) cells.put(c.getColumnIndex(), v);
			});
			if (head == null) {
				if (cells.values().stream().anyMatch(mustHave::equalsIgnoreCase)) head = cells;
				continue;
			}
			Map<String, String> record = new HashMap<>();
			for (var h : head.entrySet())
				record.putIfAbsent(h.getValue().toLowerCase(Locale.ROOT), cells.getOrDefault(h.getKey(), ""));
			out.add(record);
		}
		return out;
	}

	private static String get(Map<String, String> row, String column) {
		String v = row.getOrDefault(column.toLowerCase(Locale.ROOT), "");
		return v.length() > 255 ? v.substring(0, 255) : v;
	}

	/** Ids and codes typed as numbers come through as "100574.0". */
	private static String code(String v) {
		return v.endsWith(".0") ? v.substring(0, v.length() - 2) : v;
	}

	private static String key(String... parts) {
		return String.join("|", parts).toLowerCase(Locale.ROOT);
	}

	private static void remember(Map<String, String> list, String name) {
		if (!name.isEmpty()) list.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
	}

	// ---- catalogue sheets ----

	private int loadCatalogue(Workbook wb, Map<String, String> taskList, Map<String, String> subtaskList) {
		Map<String, WorkCatalogue> found = new LinkedHashMap<>();
		for (var r : table(wb, MASTER, "SubTask")) {
			WorkCatalogue c = entry(found, "Current", get(r, "Task"), get(r, "SubTask"));
			if (c == null) continue;
			c.setClassification(get(r, "Standard classification"));
			c.setWorkState(get(r, "Work state"));
			remember(taskList, c.getTaskName());
			remember(subtaskList, c.getSubtaskName());
		}
		for (var r : table(wb, "3. Mapping Standard Task and Su", "SubTask")) {
			WorkCatalogue c = found.get(key("Current", get(r, "Task"), get(r, "SubTask")));
			if (c == null) continue;
			c.setProposedTaskName(first(get(r, "Proposed Task name_V2"), get(r, "Proposed Task name")));
			c.setProposedSubtaskName(first(get(r, "Proposed Subtask name_V2"), get(r, "Proposed Subtask name")));
		}
		String[][] proposals = { { "2. Task & SubTask Classificatio", "Proposed standard" },
				{ "4. Proposed Rework", "Proposed rework" }, { "5. Proposed Manager Supervisor", "Proposed manager" } };
		for (String[] p : proposals) {
			for (var r : table(wb, p[0], "L2: Task Name")) {
				WorkCatalogue c = entry(found, p[1], get(r, "L2: Task Name"), get(r, "L3: SubTask Name"));
				if (c == null) continue;
				c.setClassification(get(r, "Standard classification"));
				c.setWorkState(get(r, "Work State"));
				c.setBillingStatus(get(r, "Billing status"));
				c.setApplicableRole(get(r, "Applicable role"));
				c.setGuidance(first(get(r, "Use and billing rule"), get(r, "When to use")));
				c.setDecision(get(r, "Management decision"));
			}
		}
		if (!found.isEmpty()) { // the workbook is the master copy of the catalogue
			var all = catalogue.findAll();
			var kept = all.stream().filter(WorkCatalogue::isManual).map(c -> key(c.getSource(), c.getTaskName(), c.getSubtaskName()))
					.collect(java.util.stream.Collectors.toSet());
			catalogue.deleteAllInBatch(all.stream().filter(c -> !c.isManual()).toList());
			catalogue.saveAll(found.entrySet().stream().filter(e -> !kept.contains(e.getKey())).map(Map.Entry::getValue).toList());
		}
		return found.size();
	}

	private static String first(String a, String b) {
		return a.isEmpty() ? b : a;
	}

	private static WorkCatalogue entry(Map<String, WorkCatalogue> found, String source, String task, String subtask) {
		if (task.isEmpty() || subtask.isEmpty()) return null;
		return found.computeIfAbsent(key(source, task, subtask), k -> new WorkCatalogue(source, task, subtask));
	}

	private int saveNames(Map<String, String> taskList, Map<String, String> subtaskList) {
		taskNames.findAll().forEach(n -> taskList.remove(n.getName().toLowerCase(Locale.ROOT)));
		subtaskNames.findAll().forEach(n -> subtaskList.remove(n.getName().toLowerCase(Locale.ROOT)));
		taskNames.saveAll(taskList.values().stream().map(TaskNameOption::new).toList());
		subtaskNames.saveAll(subtaskList.values().stream().map(SubtaskNameOption::new).toList());
		return taskList.size() + subtaskList.size();
	}

	// ---- projects, tasks, subtasks ----

	private static Office office(String location) {
		for (Office o : Office.values())
			if (o.name().equalsIgnoreCase(location)) return o;
		return Office.OTHER;
	}

	/** returns new projects, new tasks, new subtasks, skipped rows */
	private int[] loadProjects(Workbook wb, Map<String, String> taskList, Map<String, String> subtaskList) {
		List<Map<String, String>> rows = table(wb, LINKS, "project_code");
		int[] made = new int[4];
		if (rows.isEmpty()) return made;

		// The export has no client column, so migrated projects sit under one client until they are reassigned.
		Client client = clients.findByClientCode(CLIENT_CODE).orElseGet(() -> {
			Client c = new Client();
			c.setClientCode(CLIENT_CODE);
			c.setClientName("PMP migration (client to be assigned)");
			return clients.save(c);
		});
		Map<String, Project> byCode = new HashMap<>();
		projects.findAll().forEach(p -> byCode.put(p.getProjectCode().toLowerCase(Locale.ROOT), p));
		Task downTime = tasks.findByTaskName(defaultTaskName).orElse(null);

		Map<String, Project> byPmpId = new HashMap<>();
		Map<String, Task> taskById = new HashMap<>();
		Map<String, Subtask> subtaskById = new HashMap<>();

		java.util.Set<Project> createdNow = new java.util.HashSet<>();
		int done = 0;
		for (var r : rows) {
			UploadProgress.set(15 + done++ * 75 / rows.size());
			String pmpId = code(get(r, "project_id")), projectCode = code(get(r, "project_code")),
					projectName = get(r, "project"), taskId = code(get(r, "task_id")), taskName = get(r, "task"),
					subtaskId = code(get(r, "subtask_id")), subtaskName = get(r, "subtask");
			if (pmpId.isEmpty() || projectName.isEmpty() || taskName.isEmpty() || subtaskName.isEmpty()) {
				made[3]++;
				continue;
			}
			if (projectCode.isEmpty()) projectCode = "PMP-" + pmpId;

			Project project = byPmpId.get(pmpId);
			if (project == null) {
				// Two PMP projects may share a code; the later one gets its PMP id added.
				String use = projectCode;
				Project there = byCode.get(use.toLowerCase(Locale.ROOT));
				if (there != null && !there.getBareName().equalsIgnoreCase(projectName)) {
					use = projectCode + "-" + pmpId;
					there = byCode.get(use.toLowerCase(Locale.ROOT));
				}
				if (there == null) {
					there = new Project();
					there.setProjectCode(use);
					there.setProjectName(projectName);
					there.setClient(client);
					there.setOffice(office(get(r, "location")));
					there.setArchived(!get(r, "project_state").equalsIgnoreCase("Active"));
					if (there.isArchived()) there.setSubTaskStatus(SubTaskStatus.CLOSED);
					if (downTime != null) there.getTasks().add(downTime);
					projects.save(there);
					createdNow.add(there);
					byCode.put(use.toLowerCase(Locale.ROOT), there);
					made[0]++;
				}
				// Merged duplicates: if any copy is active in PMP, the project is active.
				if (createdNow.contains(there) && get(r, "project_state").equalsIgnoreCase("Active")) {
					there.setArchived(false);
					there.setSubTaskStatus(SubTaskStatus.OPEN);
				}
				byPmpId.put(pmpId, there);
				project = there;
			}

			// A PMP task is shared by many projects: create it once and link it to each.
			Task task = taskById.get(taskId + "|" + taskName);
			Task onProject = project.getTasks().stream().filter(t -> t.getTaskName().equalsIgnoreCase(taskName))
					.findFirst().orElse(null);
			if (task == null) {
				task = onProject;
				if (task == null) {
					task = new Task();
					task.setTaskName(taskName);
					tasks.save(task);
					made[1]++;
				}
				taskById.put(taskId + "|" + taskName, task);
			}
			if (onProject == null) project.getTasks().add(task);

			String sKey = subtaskId + "|" + subtaskName + "|" + task.getId();
			Subtask subtask = subtaskById.get(sKey);
			if (subtask == null) {
				subtask = task.getSubtasks().stream().filter(x -> x.getSubtaskName().equalsIgnoreCase(subtaskName))
						.findFirst().orElse(null);
				if (subtask == null) {
					subtask = new Subtask();
					subtask.setSubtaskName(subtaskName);
					subtask.setUnitType(UnitType.HOURS);
					subtask.setSubTaskStatus(SubTaskStatus.OPEN);
					subtask.setTargetProductivity(0); // the export has no targets; set them in Subtasks
					subtask.setUpperBoundProductivity(0);
					subtasks.save(subtask);
					task.getSubtasks().add(subtask);
					made[2]++;
				}
				subtaskById.put(sKey, subtask);
			}
			remember(taskList, taskName);
			remember(subtaskList, subtaskName);
		}
		UploadProgress.set(92);
		return made;
	}
}
