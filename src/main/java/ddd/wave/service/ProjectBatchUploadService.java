package ddd.wave.service;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import ddd.wave.entity.Client;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Role;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.ProjectManagerRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.BatchUploadResult;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

@Service
public class ProjectBatchUploadService {

	@Autowired
	private ClientRepository clientRepository;
	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private TaskRepository taskRepository;
	@Autowired
	private SubtaskRepository subtaskRepository;
	@Autowired
	private SupervisorRepository supervisorRepository;
	@Autowired
	private RoleRepository roleRepository;
	@Autowired
	private ProjectManagerRepository projectManagerRepository;
	@Autowired
	private BCryptPasswordEncoder bCryptPasswordEncoder;

	private final TransactionTemplate tx;

	@org.springframework.beans.factory.annotation.Autowired
	private OfficeScope officeScope;

	@Autowired
	public ProjectBatchUploadService(PlatformTransactionManager txManager) {
		this.tx = new TransactionTemplate(txManager);
	}

	@Value("${default.project.manager.fullname}")
	private String defaultPmFullname;
	@Value("${default.project.manager.username}")
	private String defaultPmUsername;
	@Value("${default.project.manager.email}")
	private String defaultPmEmail;
	@Value("${default.project.manager.startpassword}")
	private String defaultPmStartPassword;

	@Value("${default.supervisor.fullname}")
	private String defaultSupervisorFullname;
	@Value("${default.supervisor.username}")
	private String defaultSupervisorUsername;
	@Value("${default.supervisor.email}")
	private String defaultSupervisorEmail;
	@Value("${default.supervisor.startpassword}")
	private String defaultSupervisorStartPassword;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@Value("${default.task.name}")
	private String defaultTaskName;

	private String getString(Row row, int idx) {
		Cell c = row.getCell(idx, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
		return SheetGrid.text(new org.apache.poi.ss.usermodel.DataFormatter(Locale.ROOT), c);
	}

	/** "40", "40.0" and " 40 " all read as 40; "40.5" or text is refused. */
	private static int wholeNumber(String raw) {
		java.math.BigDecimal d = new java.math.BigDecimal(raw.trim().replace(",", ""));
		return d.stripTrailingZeros().intValueExact();
	}

	// safer enum parsing (tolerates case & spaces)
	private <E extends Enum<E>> E safeEnum(Class<E> enumType, String raw, E fallback) {
		if (raw == null || raw.isBlank())
			return fallback;
		try {
			String norm = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
			return Enum.valueOf(enumType, norm);
		} catch (Exception ignored) {
			return fallback;
		}
	}

	// ---------- PHASE 1: parse + validate (NO SAVES) ----------
	private static class RowPlan {
		int rowNum;
		String clientCode;
		String projectCode;
		String projectName;
		Office office;
		ServiceLine serviceLine;
		SubTaskStatus projectStatus;
		String taskName;
		String subtaskName;
		UnitType subtaskUnitType;
		SubTaskStatus subtaskStatus;
		int subtaskProd;
		int upperBoundProd;
	}

	private static class ParseResult {
		final List<RowPlan> rows = new java.util.ArrayList<>();
		String error; // null when OK
	}

	private ParseResult parseAndValidate(MultipartFile file) {
		ParseResult pr = new ParseResult();

		try (Workbook wb = new XSSFWorkbook(file.getInputStream())) {
			// Every tab that has the columns is read; other tabs (notes, lists) are passed over.
			Set<String> seenTriples = new HashSet<>(); // duplicates within the FILE (same project+task+subtask)
			String lacking = null;
			boolean any = false;
			for (Sheet sheet : wb) {
			Row header = sheet.getRow(0);
			if (header == null) continue;
			String where = sheet.getSheetName() + ", row ";

			Map<String, Integer> colIdx = new HashMap<>();
			for (Cell c : header) {
				colIdx.put(SheetGrid.text(new org.apache.poi.ss.usermodel.DataFormatter(Locale.ROOT), c), c.getColumnIndex());
			}

			List<String> required = List.of("ClientID", "ProjectID", "ProjectName", "Office", "ServiceLine",
					"ProjectStatus", "TaskName", "SubtaskName", "SubtaskUnitType", "SubtaskStatus",
					"SubtaskProductivity", "SubtaskUpperBoundProductivity");
			List<String> missing = new java.util.ArrayList<>();
			for (String req : required)
				if (!colIdx.containsKey(req))
					missing.add(req);
			if (!missing.isEmpty()) {
				if (lacking == null) lacking = String.join(", ", missing);
				continue;
			}
			any = true;


			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
				Row row = sheet.getRow(i);
				if (row == null)
					continue;

				String clientIdStr = getString(row, colIdx.get("ClientID"));
				String projectCode = getString(row, colIdx.get("ProjectID"));
				String projectName = getString(row, colIdx.get("ProjectName"));
				String officeStr = getString(row, colIdx.get("Office"));
				String serviceLineStr = getString(row, colIdx.get("ServiceLine"));
				String statusStr = getString(row, colIdx.get("ProjectStatus"));
				String taskName = getString(row, colIdx.get("TaskName"));
				String subtaskName = getString(row, colIdx.get("SubtaskName"));
				String subtaskUnitType = getString(row, colIdx.get("SubtaskUnitType"));
				String subtaskStatus = getString(row, colIdx.get("SubtaskStatus"));
				String subtaskProductivity = getString(row, colIdx.get("SubtaskProductivity"));
				String subtaskUpperBoundProductivity = getString(row, colIdx.get("SubtaskUpperBoundProductivity"));

				// optional: stop if whole row blank
				if (clientIdStr.isEmpty() && projectCode.isEmpty() && projectName.isEmpty() && officeStr.isEmpty()
						&& serviceLineStr.isEmpty() && statusStr.isEmpty() && taskName.isEmpty()
						&& subtaskName.isEmpty() && subtaskUnitType.isEmpty() && subtaskStatus.isEmpty()
						&& subtaskProductivity.isEmpty() && subtaskUpperBoundProductivity.isEmpty()) {
					break;
				}

				if (projectCode.isEmpty() || projectName.isEmpty() || clientIdStr.isEmpty()) {
					pr.error = where + (i + 1) + ": ProjectCode/Name/ClientId cannot be empty.";
					return pr;
				}

				// check client exists (read-only)
				var known = clientRepository.findByClientCode(clientIdStr);
				if (known.isEmpty() || (clientRepository.existsByListedTrue() && !known.get().isListed())) {
					pr.error = where + (i + 1) + ": no Client with ID " + clientIdStr + " on the client list";
					return pr;
				}

				// parse numbers
				int subtaskProd, upperBoundProd;
				try {
					subtaskProd = wholeNumber(subtaskProductivity);
					upperBoundProd = wholeNumber(subtaskUpperBoundProductivity);
				} catch (NumberFormatException | ArithmeticException e) {
					pr.error = where + (i + 1) + ": Productivity and Upper Bound must be integers.";
					return pr;
				}
				if (upperBoundProd <= subtaskProd) {
					pr.error = where + (i + 1)
							+ ": Upper bound productivity must be greater than subtask productivity.";
					return pr;
				}

				// parse enums (fail if unknown)
				Office office = safeEnum(Office.class, officeStr, null);
				if (office == null) {
					pr.error = where + (i + 1) + ": Invalid Office: " + officeStr;
					return pr;
				}

				// An Admin with an office only adds to their own office.
				var signedIn = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
				Office own = signedIn == null ? null : officeScope.limit(signedIn.getName());
				if (own != null && (office != own || projectRepository.findByProjectCode(projectCode)
						.map(p -> p.getOffice() != null && p.getOffice() != own).orElse(false))) {
					pr.error = where + (i + 1) + ": you can only add to " + own + " projects, your own office.";
					return pr;
				}

				ServiceLine serviceLine = safeEnum(ServiceLine.class, serviceLineStr, null);
				if (serviceLine == null) {
					pr.error = where + (i + 1) + ": Invalid ServiceLine: " + serviceLineStr;
					return pr;
				}

				SubTaskStatus projStatus = safeEnum(SubTaskStatus.class, statusStr, SubTaskStatus.OPEN);
				UnitType unitType = safeEnum(UnitType.class, subtaskUnitType, null);
				if (unitType == null) {
					pr.error = where + (i + 1) + ": Invalid SubtaskUnitType: " + subtaskUnitType;
					return pr;
				}

				SubTaskStatus stStatus = safeEnum(SubTaskStatus.class, subtaskStatus, SubTaskStatus.OPEN);

				// dup within file
				String triple = projectCode + "|" + taskName + "|" + subtaskName;
				if (!seenTriples.add(triple)) {
					pr.error = where + (i + 1) + ": duplicate Project/Task/Subtask in file: " + triple;
					return pr;
				}

				// check task already exists in DB for that project
				List<Task> tasks = projectRepository.findTasksByProjectCodeAndTaskName(projectCode, taskName);
				if (!tasks.isEmpty()) {
					pr.error = where + (i + 1) + ": Task '" + taskName + "' already exists in project " + projectCode;
					return pr;
				}

				RowPlan plan = new RowPlan();
				plan.rowNum = i + 1;
				plan.clientCode = clientIdStr;
				plan.projectCode = projectCode;
				plan.projectName = projectName;
				plan.office = office;
				plan.serviceLine = serviceLine;
				plan.projectStatus = projStatus;
				plan.taskName = taskName;
				plan.subtaskName = subtaskName;
				plan.subtaskUnitType = unitType;
				plan.subtaskStatus = stStatus;
				plan.subtaskProd = subtaskProd;
				plan.upperBoundProd = upperBoundProd;

				pr.rows.add(plan);
			}
			}
			if (!any) pr.error = lacking == null ? "Missing header row." : "Missing required column(s): " + lacking;
		} catch (IOException e) {
			pr.error = "Failed to read Excel file: " + e.getMessage();
		}

		return pr;
	}

	// ---------- PHASE 2: persist (ONE TRANSACTION) ----------
	private BatchUploadResult persistAll(List<RowPlan> rows) {
		BatchUploadResult result = new BatchUploadResult();

		// defaults (created/linked inside the same TX)
		Role pmRole = Optional.ofNullable(roleRepository.findByName("ROLE_MANAGER")).orElseGet(() -> {
			Role r = new Role();
			r.setName("ROLE_MANAGER");
			return roleRepository.save(r);
		});
		Role supRole = Optional.ofNullable(roleRepository.findByName("ROLE_SUPERVISOR")).orElseGet(() -> {
			Role r = new Role();
			r.setName("ROLE_SUPERVISOR");
			return roleRepository.save(r);
		});

		ProjectManager defaultPm = projectManagerRepository.findByUsername(defaultPmUsername).orElseGet(() -> {
			ProjectManager pm = new ProjectManager();
			pm.setFullName(defaultPmFullname);
			pm.setEmail(defaultPmEmail);
			pm.setUsername(defaultPmUsername);
			pm.setPassword(bCryptPasswordEncoder.encode(defaultPmStartPassword));
			pm.setRoles(new HashSet<>(List.of(pmRole)));
			pm.setTasks(new HashSet<>());
			return projectManagerRepository.save(pm);
		});

		Supervisor defaultSupervisor = Optional
				.ofNullable(supervisorRepository.findByUsername(defaultSupervisorUsername)).orElseGet(() -> {
					Supervisor s = new Supervisor();
					s.setFullName(defaultSupervisorFullname);
					s.setEmail(defaultSupervisorEmail);
					s.setUsername(defaultSupervisorUsername);
					s.setPassword(bCryptPasswordEncoder.encode(defaultSupervisorStartPassword));
					s.setRoles(new HashSet<>(List.of(supRole)));
					s.setSubtasks(new HashSet<>());
					return supervisorRepository.save(s);
				});

		Task defaultTask = taskRepository.findByTaskName(defaultTaskName).orElseGet(() -> {
			Task t = new Task();
			t.setTaskName(defaultTaskName);
			return taskRepository.save(t);
		});

		defaultPm.getTasks().add(defaultTask);
		projectManagerRepository.save(defaultPm);

		for (String subName : defaultSubtaskNames) {
			Subtask st = Optional.ofNullable(subtaskRepository.findBySubtaskName(subName)).orElseGet(() -> {
				Subtask s = new Subtask();
				s.setSubtaskName(subName);
				s.setUnitType(UnitType.HOURS);
				s.setTargetProductivity(0);
				s.setUpperBoundProductivity(0);
				s.setSubTaskStatus(SubTaskStatus.OPEN);
				return subtaskRepository.save(s);
			});
			defaultTask.addSubtask(st);
			taskRepository.save(defaultTask);
			defaultSupervisor.getSubtasks().add(st);
		}
		supervisorRepository.save(defaultSupervisor);

		Map<String, Project> projectByCode = new HashMap<>();
		Map<String, Task> taskByProjAndName = new HashMap<>();
		Map<String, Subtask> subtaskByProjTaskAndName = new HashMap<>();

		int handled = 0;
		for (RowPlan r : rows) {
			ddd.wave.config.UploadProgress.set(10 + handled++ * 85 / rows.size());
			Client client = clientRepository.findByClientCode(r.clientCode).orElseThrow();

			Project project = projectByCode.computeIfAbsent(r.projectCode,
					code -> projectRepository.findByProjectCode(code).orElseGet(() -> {
						Project p = new Project();
						p.setProjectCode(code);
						p.setProjectName(r.projectName);
						p.setClient(client);
						p.setOffice(r.office);
						p.setServiceLine(r.serviceLine);
						p.setSubTaskStatus(r.projectStatus != null ? r.projectStatus : SubTaskStatus.OPEN);
						Project saved = projectRepository.save(p);
						result.setProjectsCreated(result.getProjectsCreated() + 1);
						return saved;
					}));

			// keep project up to date and link default task
			project.setProjectName(r.projectName);
			project.setClient(client);
			project.setOffice(r.office);
			project.setServiceLine(r.serviceLine);
			project.setSubTaskStatus(r.projectStatus != null ? r.projectStatus : SubTaskStatus.OPEN);
			project.addTask(defaultTask);
			projectRepository.save(project);

			String taskKey = r.projectCode + "|" + r.taskName;
			Task task = taskByProjAndName.computeIfAbsent(taskKey, k -> {
				Task t = new Task();
				t.setTaskName(r.taskName);
				Task saved = taskRepository.save(t);
				result.setTasksCreated(result.getTasksCreated() + 1);

				project.addTask(saved);
				projectRepository.save(project);

				defaultPm.getTasks().add(saved);
				projectManagerRepository.save(defaultPm);
				return saved;
			});

			// String subtaskKey = taskKey + "|" + r.subtaskName;

			Subtask subtask = new Subtask();

			subtask.setSubtaskName(r.subtaskName);
			subtask.setUnitType(r.subtaskUnitType);
			subtask.setSubTaskStatus(r.subtaskStatus != null ? r.subtaskStatus : SubTaskStatus.OPEN);
			subtask.setTargetProductivity(r.subtaskProd);
			subtask.setUpperBoundProductivity(r.upperBoundProd);
			subtaskRepository.save(subtask);
			result.setSubtasksCreated(result.getSubtasksCreated() + 1);

			task.addSubtask(subtask);
			taskRepository.save(task);

			defaultSupervisor.getSubtasks().add(subtask);
			supervisorRepository.save(defaultSupervisor);
		}

		// (optional) flushes; any runtime error will roll back the whole tx
		projectRepository.flush();
		taskRepository.flush();
		projectManagerRepository.flush();
		supervisorRepository.flush();
		subtaskRepository.flush();

		return result;
	}

	// ---------- Public API ----------
	// No @Transactional here: we validate first (no writes),
	// then open a single TX for all writes.
	public BatchUploadResult processExcel(MultipartFile file) {
		BatchUploadResult result = new BatchUploadResult();

		// PHASE 1: validate
		ddd.wave.config.UploadProgress.set(5);
		ParseResult pr = parseAndValidate(file);
		if (pr.error != null) {
			result.getErrors().add(pr.error);
			return result; // nothing saved
		}

		// PHASE 2: persist (one transaction)
		return tx.execute(status -> {
			try {
				return persistAll(pr.rows);
			} catch (RuntimeException ex) {
				status.setRollbackOnly();
				throw ex; // bubble up; controller can map to 400/500 as desired
			}
		});
	}
}
