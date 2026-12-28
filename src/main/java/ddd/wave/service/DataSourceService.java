package ddd.wave.service;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import ddd.wave.entity.Client;
import ddd.wave.entity.Project;
import ddd.wave.entity.SheetSource;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.SubtaskNameOption;
import ddd.wave.entity.Task;
import ddd.wave.entity.TaskNameOption;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SheetSourceRepository;
import ddd.wave.repo.SubtaskNameOptionRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskNameOptionRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

/**
 * Reads the data sources and brings WAVE in line: clients, their projects, and each project's tasks and subtasks.
 * It adds and updates. What is taken out of a source is archived (clients, projects) or disabled (tasks,
 * subtasks), never deleted, so time already logged stays; it comes back if the source lists it again. Google sources are checked at start-up, on a timer and with "Refresh source".
 */
@Service
public class DataSourceService {

	private static final Logger log = LoggerFactory.getLogger(DataSourceService.class);
	/** Projects whose client no source names yet. */
	private static final String UNASSIGNED = "PMP-MIGRATION";

	private final SheetSourceRepository sources;
	private final ClientRepository clients;
	private final ProjectRepository projects;
	private final TaskRepository tasks;
	private final SubtaskRepository subtasks;
	private final TaskNameOptionRepository taskNames;
	private final SubtaskNameOptionRepository subtaskNames;
	private final PmpImportService pmp;
	private final GoogleSheets google;
	private final TransactionTemplate tx;

	@Value("${default.task.name:Project Down Time}")
	private String defaultTaskName;

	/** The sources every installation starts with: name|link|copy shipped with WAVE (data/sources). */
	@Value("${wave.sources.defaults:Adaptive Client List|https://docs.google.com/spreadsheets/d/1tohdkdpuaH0Tp36A0zrNtmJvMf0cG8TetG9fgPIsiGw|client-list.xlsx;"
			+ "PMP/PRS tasks and subtasks|https://docs.google.com/spreadsheets/d/12oPLygGnOifyUBFH3UTZfPX4zl1nBLvi-pNvCNij15Q|pmp-tasks.xlsx}")
	private String defaults;

	private long lastSoon;

	private record Default(String name, String sheetId, String copy) {
	}

	private List<Default> defaultSources() {
		List<Default> out = new ArrayList<>();
		for (String entry : defaults.split(";")) {
			String[] p = entry.split("\\|");
			if (p.length >= 2 && GoogleSheets.sheetId(p[1]) != null)
				out.add(new Default(p[0].trim(), GoogleSheets.sheetId(p[1]), p.length > 2 ? p[2].trim() : null));
		}
		return out;
	}

	public DataSourceService(SheetSourceRepository sources, ClientRepository clients, ProjectRepository projects, TaskRepository tasks,
			SubtaskRepository subtasks, TaskNameOptionRepository taskNames, SubtaskNameOptionRepository subtaskNames,
			PmpImportService pmp, GoogleSheets google, TransactionTemplate tx) {
		this.sources = sources;
		this.clients = clients;
		this.projects = projects;
		this.tasks = tasks;
		this.subtasks = subtasks;
		this.taskNames = taskNames;
		this.subtaskNames = subtaskNames;
		this.pmp = pmp;
		this.google = google;
		this.tx = tx;
	}

	@org.springframework.beans.factory.annotation.Autowired
	private PeopleSheetService people;

	public SheetSource add(String name, String sheetId, String kind) {
		SheetSource s = add(name, sheetId);
		s.setKind(kind);
		return sources.save(s);
	}

	public boolean isPeople(Long id) {
		return sources.findById(id).map(s -> "PEOPLE".equals(s.getKind())).orElse(false);
	}

	@jakarta.persistence.PersistenceContext
	private jakarta.persistence.EntityManager entities;

	public List<SheetSource> all() {
		return sources.findAll();
	}

	@Async
	@EventListener(ApplicationReadyEvent.class)
	public void atStart() {
		if (sources.count() == 0) defaultSources().forEach(d -> add(d.name(), d.sheetId()));
		refreshAll();
	}

	/** Every Google source; one that has never been read starts from the copy shipped with WAVE. */
	@Scheduled(cron = "${wave.sources.cron:0 */15 * * * *}")
	void scheduledRefresh() {
		if (counts.claim("sources", java.time.Duration.ofMinutes(5))) refreshAll();
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.cluster.SharedCounters counts;

	public synchronized void refreshAll() {
		for (SheetSource s : sources.findAll()) {
			if (s.getSheetId() == null) continue;
			refresh(s.getId());
			loadCopy(s.getId());
		}
	}

	/** For list pages: check the sources in the background, at most once a minute; the next reload shows the result. */
	@Async
	public void refreshSoon() {
		synchronized (defaults) {
			if (System.currentTimeMillis() - lastSoon < 60_000) return;
			lastSoon = System.currentTimeMillis();
		}
		refreshAll();
	}

	private void loadCopy(Long id) {
		SheetSource source = sources.findById(id).orElseThrow();
		if (source.getLastHash() != null || source.isWaiting()) return;
		defaultSources().stream().filter(d -> d.copy() != null && d.sheetId().equals(source.getSheetId())).findFirst().ifPresent(d -> {
			try (var in = getClass().getResourceAsStream("/data/sources/" + d.copy())) {
				if (in == null) return;
				String why = source.getLastResult();
				byte[] copy = in.readAllBytes();
				String loaded = commit(id, copy, false, hash(copy)); // shipped with WAVE: nothing to review
				SheetSource now = sources.findById(id).orElseThrow();
				if (!now.isLastFailed()) record(now, "Loaded from the copy shipped with WAVE. " + loaded + " Live sheet: " + why, true);
			} catch (Exception e) {
				log.warn("Could not read the shipped copy {}", d.copy(), e);
			}
		});
	}

	/** The client "batch upload": adds to the client list source, without dropping what it listed before. */
	public synchronized String uploadClientList(byte[] file) {
		List<Default> d = defaultSources();
		SheetSource source = sources.findAll().stream().filter(s -> !d.isEmpty() && d.get(0).sheetId().equals(s.getSheetId())).findFirst()
				.or(() -> sources.findAll().stream().filter(s -> s.getClientKeys() != null).findFirst())
				.orElseGet(() -> add(d.isEmpty() ? "Client list" : d.get(0).name(), d.isEmpty() ? null : d.get(0).sheetId()));
		return apply(source.getId(), file, true);
	}

	public SheetSource add(String name, String sheetId) {
		SheetSource s = new SheetSource();
		s.setName(name.length() > 150 ? name.substring(0, 150) : name);
		s.setSheetId(sheetId);
		return sources.save(s);
	}

	/** Points a source at another Google sheet and reads it straight away. */
	public synchronized String changeLink(Long id, String sheetId) {
		SheetSource source = sources.findById(id).orElseThrow();
		if (sheetId.equals(source.getSheetId())) return refresh(id);
		byte[] file = null;
		try {
			file = google.download(sheetId);
			if (!"PEOPLE".equals(source.getKind())) checkLayout(source, file);
		} catch (Exception e) {
			// Readable but laid out differently: keep the old link. Unreadable: keep the new one and say why.
			if (file != null) return failed(source, new IllegalArgumentException("Link not changed. " + e.getMessage()));
		}
		source.setSheetId(sheetId);
		source.setLastHash(null); // a different sheet: compare it from scratch
		source.setSkippedHash(null);
		clearPending(source);
		sources.save(source);
		return refresh(id);
	}

	/** What this source must hold: what it held before, or what the two standard sources are known to hold. */
	private Set<String> expected(SheetSource source) {
		if (source.getLayout() != null) return new java.util.TreeSet<>(List.of(source.getLayout().split(",")));
		if (source.getKind() != null) return Set.of(source.getKind());
		List<Default> d = defaultSources();
		for (int i = 0; i < d.size(); i++) {
			if (d.get(i).name().equals(source.getName())) return Set.of(i == 0 ? "CLIENTS" : "TASKS");
		}
		return Set.of();
	}

	private void checkLayout(SheetSource source, byte[] file) throws Exception {
		try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file))) {
			checkLayout(source, SheetMapper.read(wb));
		}
	}

	private void checkLayout(SheetSource source, SheetMapper.Content content) {
		Set<String> found = SheetMapper.layout(content);
		if (found.isEmpty()) {
			throw new IllegalArgumentException("No table found. A tab needs column headings such as Client, Project, Task and SubTask.");
		}
		List<String> missing = expected(source).stream().filter(k -> !found.contains(k))
				.map(k -> k.equals("CLIENTS") ? "client and project columns (Client ID & Name, Project ID & Name)" : "task and subtask columns (task, subtask)")
				.toList();
		if (!missing.isEmpty()) {
			throw new IllegalArgumentException("This does not look like " + source.getName() + ": it has no " + String.join(" or ", missing)
					+ ". Download the sample to see the layout.");
		}
	}

	/** Stops reading a source. What it brought in stays; its clients stay offered only if another source lists them. */
	public synchronized void remove(Long id) {
		sources.deleteById(id);
		tx.executeWithoutResult(status -> relist());
	}

	/** Fetches a Google source and compares it with what WAVE holds. Returns the report to show. */
	public synchronized String refresh(Long id) {
		SheetSource source = sources.findById(id).orElseThrow();
		try {
			if (source.getSheetId() == null) throw new IllegalStateException("This source is a file. Upload the newer file to refresh it.");
			return apply(source, google.download(source.getSheetId()), false);
		} catch (Exception e) {
			return failed(source, e);
		}
	}

	/** The same comparison, from an Excel file uploaded for this source. */
	public synchronized String refreshFromFile(Long id, byte[] file) {
		return apply(id, file, false);
	}

	private String apply(Long id, byte[] file, boolean partial) {
		SheetSource source = sources.findById(id).orElseThrow();
		try {
			return apply(source, file, partial);
		} catch (Exception e) {
			return failed(source, e);
		}
	}

	private String failed(SheetSource source, Exception e) {
		log.warn("Data source '{}': {}", source.getName(), e.toString());
		String why = e.getMessage() == null ? "Could not read the source." : e.getMessage();
		return record(source, source.getLastHash() == null ? why : why + " The data loaded earlier is still in use.", true);
	}

	private String record(SheetSource source, String result, boolean failed) {
		source.setLastChecked(LocalDateTime.now());
		source.setLastResult(result.length() > 1000 ? result.substring(0, 1000) : result);
		source.setLastFailed(failed);
		sources.save(source);
		return source.getLastResult();
	}

	/** New content is not saved here: it waits until somebody has looked at it (see {@link #commit}). */
	private String apply(SheetSource source, byte[] file, boolean partial) throws Exception {
		String hash = hash(file);
		boolean peopleSource = "PEOPLE".equals(source.getKind());
		if (hash.equals(source.getLastHash()) && (peopleSource || source.getLayout() != null && source.getItemKeys() != null)) {
			clearPending(source);
			return record(source, "No new data. The source has not changed since it was last read.", false);
		}
		if (hash.equals(source.getSkippedHash())) return record(source, "No new data. The last change was discarded.", false);
		if (hash.equals(source.getPendingHash())) return record(source, source.getLastResult(), false);
		Long id = source.getId();
		String would = run(id, file, partial, true);
		// nothing would change, so there is nothing to look at
		if (would.startsWith("No new data. Every") && !would.contains("nothing was removed")) return commit(id, file, partial, hash);
		SheetSource now = sources.findById(id).orElseThrow();
		now.setPendingFile(file);
		now.setPendingHash(hash);
		now.setPendingPartial(partial);
		return record(now, "Waiting for your review, nothing is saved yet. " + would, false);
	}

	/** Reads the file into WAVE; a dry run does all the work and then undoes it, to say what would happen. */
	private String run(Long id, byte[] file, boolean partial, boolean dry) throws Exception {
		try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file))) {
			return tx.execute(status -> {
				SheetSource source = sources.findById(id).orElseThrow();
				String report;
				if ("PEOPLE".equals(source.getKind())) {
					report = people.apply(source, wb);
				} else {
					SheetMapper.Content content = SheetMapper.read(wb);
					checkLayout(source, content);
					Counts counts = new Sync(source, partial).run(content);
					counts.catalogue = pmp.refreshCatalogue(wb);
					if (!partial || source.getLayout() == null) source.setLayout(String.join(",", SheetMapper.layout(content)));
					report = counts.report() + " Tabs read: " + String.join(", ", content.tabs()) + "."
							+ (content.skipped().isEmpty() ? "" : " Not read (no column headings WAVE knows): " + String.join(", ", content.skipped()) + ".");
				}
				if (dry) status.setRollbackOnly();
				else sources.save(source);
				return report;
			});
		} finally {
			// what a dry run changed in memory must never reach the database
			if (dry) entities.clear();
		}
	}

	/** Saves what was waiting, with the corrections made on screen. */
	public synchronized String commit(Long id, String changes) {
		SheetSource source = sources.findById(id).orElseThrow();
		if (source.getPendingFile() == null) return "Nothing is waiting to be saved.";
		try {
			return commit(id, SheetGrid.edited(source.getPendingFile(), changes), source.isPendingPartial(), source.getPendingHash());
		} catch (Exception e) {
			log.warn("Data source '{}' not saved: {}", source.getName(), e.toString());
			return "Not saved: " + (e.getMessage() == null ? "could not read the data." : e.getMessage());
		}
	}

	private String commit(Long id, byte[] file, boolean partial, String hash) throws Exception {
		String report = run(id, file, partial, false);
		SheetSource now = sources.findById(id).orElseThrow();
		now.setLastHash(hash); // of the sheet as read, so corrections made here are not offered back
		clearPending(now);
		return record(now, report, false);
	}

	public synchronized String discard(Long id) {
		SheetSource source = sources.findById(id).orElseThrow();
		source.setSkippedHash(source.getPendingHash());
		clearPending(source);
		return record(source, "Discarded. Nothing was saved.", false);
	}

	/** What saving the waiting data as it is would do, and the data itself. */
	public record Review(String would, List<Map<String, Object>> tabs) {
	}

	public synchronized Review review(Long id) {
		SheetSource source = sources.findById(id).orElseThrow();
		byte[] file = source.getPendingFile();
		if (file == null) return null;
		try {
			boolean partial = source.isPendingPartial();
			return new Review(run(id, file, partial, true), SheetGrid.tabs(file));
		} catch (Exception e) {
			throw new IllegalStateException(e.getMessage(), e);
		}
	}

	public boolean isWaiting(Long id) {
		return sources.findById(id).map(SheetSource::isWaiting).orElse(false);
	}

	private static void clearPending(SheetSource s) {
		s.setPendingFile(null);
		s.setPendingHash(null);
		s.setPendingPartial(false);
	}

	private static String hash(byte[] file) throws java.security.NoSuchAlgorithmException {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
	}

	/** Clients are offered while at least one source lists them. Nothing changes until some source lists a client. */
	private void relist() {
		Set<String> listed = new HashSet<>();
		for (SheetSource s : sources.findAll()) {
			if (s.getClientKeys() != null) listed.addAll(List.of(s.getClientKeys().split("\n")));
		}
		listed.remove("");
		if (listed.isEmpty()) return;
		for (Client c : clients.findAll()) {
			boolean on = listed.contains(key(c.getClientCode()));
			if (c.isListed() != on) c.setListed(on);
		}
	}

	private static final class Counts {
		int newClients, newProjects, moved, renamed, newTasks, newSubtasks, updatedSubtasks, newNames, catalogue, goneClients, goneProjects,
				goneTasks, goneSubtasks, goneNames, restored;
		boolean tooMany;
		final List<String> gone = new ArrayList<>();
		final List<String> examples = new ArrayList<>();

		void added(String what) {
			if (examples.size() < 4) examples.add(what);
		}

		String report() {
			List<String> parts = new ArrayList<>();
			say(parts, newClients, "new client(s)");
			say(parts, newProjects, "new project(s)");
			say(parts, moved, "project(s) moved to their client");
			say(parts, renamed, "name(s) updated");
			say(parts, newTasks, "task(s) added to projects");
			say(parts, newSubtasks, "new subtask(s)");
			say(parts, updatedSubtasks, "subtask target(s) or unit(s) updated");
			say(parts, newNames, "new name(s) in the task and subtask lists");
			say(parts, catalogue, "work catalogue change(s)");
			say(parts, restored, "item(s) restored");
			List<String> out = new ArrayList<>();
			say(out, goneProjects, "project(s)");
			say(out, goneClients, "client(s)");
			say(out, goneTasks, "task(s)");
			say(out, goneSubtasks, "subtask(s)");
			say(out, goneNames, "name(s) from the lists");
			String removed = tooMany ? " More than half of what this source held is missing, so nothing was removed. Check the sheet is complete."
					: out.isEmpty() ? "" : " Removed because the source no longer lists them: " + String.join(", ", out)
							+ (gone.isEmpty() ? "" : " (" + String.join(", ", gone) + ")") + ". Time already logged is kept.";
			if (parts.isEmpty()) return (removed.isEmpty() ? "No new data. Everything in the source is already in WAVE." : "Updated.") + removed;
			return "New data: " + String.join(", ", parts) + "." + (examples.isEmpty() ? "" : " For example: " + String.join("; ", examples) + ".") + removed;
		}

		private static void say(List<String> parts, int n, String what) {
			if (n > 0) parts.add(n + " " + what);
		}
	}

	/** One pass of one source over the database. */
	private final class Sync {
		private final SheetSource source;
		private final Counts n = new Counts();
		private final Map<String, Client> clientByCode = new HashMap<>(), clientByName = new HashMap<>();
		private final Map<String, Project> projectByCode = new HashMap<>(), projectByName = new HashMap<>(), projectById = new HashMap<>();
		/** A task or subtask with an id is shared by every project that lists it. */
		private final Map<String, Task> taskById = new HashMap<>();
		private final Map<String, Subtask> subtaskById = new HashMap<>();
		private final Set<String> listed = new HashSet<>(), named = new HashSet<>();
		/** A project listed twice keeps what its first row says, so it does not flip on every read. */
		private final Set<Long> settled = new HashSet<>();

		/** A batch upload adds to the source; it says nothing about what is missing. */
		private final boolean partial;
		private final Set<String> held = new java.util.LinkedHashSet<>(), items = new java.util.LinkedHashSet<>(),
				dropped = new java.util.LinkedHashSet<>();

		Sync(SheetSource source, boolean partial) {
			this.source = source;
			this.partial = partial;
			dropped.addAll(lines(source.getDroppedKeys()));
			for (Client c : clients.findAll()) {
				clientByCode.putIfAbsent(key(c.getClientCode()), c);
				clientByName.putIfAbsent(c.getBareName().toLowerCase(Locale.ROOT), c);
			}
			for (Project p : projects.findAll()) {
				projectByCode.put(low(p.getProjectCode()), p);
				projectByName.putIfAbsent(low(p.getBareName()), p);
			}
		}

		Counts run(SheetMapper.Content content) {
			// First note which tasks and subtasks already exist under the sheet's ids, so new projects share them.
			for (SheetMapper.Item row : content.linked()) {
				Project p = find(row);
				if (p == null || row.get("taskId").isEmpty()) continue;
				Task t = onProject(p, row.get("task"));
				if (t == null) continue;
				taskById.putIfAbsent(taskKey(row), t);
				Subtask s = inTask(t, row.get("subtask"));
				if (s != null && !row.get("subtaskId").isEmpty()) subtaskById.putIfAbsent(subtaskKey(row), s);
			}
			for (SheetMapper.Item row : content.linked()) link(row);
			saveNames(content);
			Set<String> oldClients = lines(source.getClientKeys()), oldProjects = lines(source.getProjectKeys()),
					oldItems = lines(source.getItemKeys());
			if (partial) {
				listed.addAll(oldClients);
				held.addAll(oldProjects);
				items.addAll(oldItems);
			} else {
				// What another source still lists stays.
				Set<String> otherClients = new HashSet<>(), otherProjects = new HashSet<>(), otherItems = new HashSet<>();
				for (SheetSource other : sources.findAll()) {
					if (other.getId().equals(source.getId())) continue;
					otherClients.addAll(lines(other.getClientKeys()));
					otherProjects.addAll(lines(other.getProjectKeys()));
					otherItems.addAll(lines(other.getItemKeys()));
				}
				Set<String> goneP = missing(oldProjects, held, otherProjects), goneI = missing(oldItems, items, otherItems),
						goneC = listed.isEmpty() ? Set.of() : missing(oldClients, listed, otherClients);
				// A sheet cut short or a wrong tab must not clear the system.
				n.tooMany = tooMany(goneP, oldProjects) || tooMany(goneC, oldClients) || tooMany(goneI, oldItems);
				if (n.tooMany) {
					listed.addAll(oldClients);
					held.addAll(oldProjects);
					items.addAll(oldItems);
				} else {
					Set<String> still = new HashSet<>(items);
					still.addAll(otherItems);
					removeProjects(goneP);
					removeClients(goneC);
					removeItems(goneI, still);
				}
			}
			source.setProjectKeys(String.join("\n", held));
			source.setItemKeys(String.join("\n", items));
			source.setDroppedKeys(String.join("\n", dropped));
			if (!listed.isEmpty()) source.setClientKeys(String.join("\n", listed));
			sources.save(source);
			relist();
			return n;
		}

		private void removeProjects(Set<String> codes) {
			for (String code : codes) {
				Project p = projectByCode.get(code);
				if (p == null || p.isArchived()) continue;
				p.setArchived(true);
				dropped.add("P|" + code);
				n.goneProjects++;
				if (n.gone.size() < 4) n.gone.add(p.getProjectName());
			}
		}

		/** A client with other live projects stays: it is only no longer offered for new ones. */
		private void removeClients(Set<String> codes) {
			for (String code : codes) {
				Client c = clientByCode.get(code);
				if (c == null || c.isArchived()
						|| projects.findAll().stream().anyMatch(p -> !p.isArchived() && p.getClient().getId().equals(c.getId()))) continue;
				c.setArchived(true);
				dropped.add("C|" + code);
				n.goneClients++;
				if (n.gone.size() < 4) n.gone.add(c.getClientName());
			}
		}

		private void removeItems(Set<String> keys, Set<String> still) {
			for (String key : keys) {
				String[] k = key.split("\\|", 3);
				if (k[0].equals("N")) {
					taskNames.findAll().stream().filter(x -> low(x.getName()).equals(k[1])).forEach(x -> { taskNames.delete(x); n.goneNames++; });
				} else if (k[0].equals("U")) {
					subtaskNames.findAll().stream().filter(x -> low(x.getName()).equals(k[1])).forEach(x -> { subtaskNames.delete(x); n.goneNames++; });
				} else if (k[0].equals("T")) {
					Project p = projects.findById(Long.valueOf(k[1])).orElse(null);
					Task t = tasks.findById(Long.valueOf(k[2])).orElse(null);
					if (p == null || p.isArchived() || t == null || t.getTaskName().equals(defaultTaskName) || !p.getTasks().remove(t)) continue;
					dropped.add(key);
					n.goneTasks++;
					if (t.isEnabled() && projects.findAll().stream().noneMatch(o -> o.getTasks().contains(t))) {
						t.setEnabled(false);
						dropped.add("E|" + t.getId());
					}
				} else if (k[0].equals("S")) {
					Task t = tasks.findById(Long.valueOf(k[1])).orElse(null);
					Subtask s = subtasks.findById(Long.valueOf(k[2])).orElse(null);
					if (t == null || s == null || !t.getSubtasks().contains(s) || onlyArchived(t)) continue;
					if (still.stream().anyMatch(x -> x.startsWith("S|") && x.endsWith("|" + s.getId()))) {
						t.getSubtasks().remove(s); // still listed under another task
						dropped.add(key);
					} else if (s.isEnabled()) {
						s.setEnabled(false);
						dropped.add("D|" + s.getId());
					} else continue;
					n.goneSubtasks++;
				}
			}
		}

		/** An archived project keeps its tasks as they were, so restoring it by hand brings them all back. */
		private boolean onlyArchived(Task t) {
			var on = projects.findAll().stream().filter(p -> p.getTasks().contains(t)).toList();
			return !on.isEmpty() && on.stream().allMatch(Project::isArchived);
		}

		/** A task taken off this project earlier, to put back instead of making a second one. */
		private Task droppedTask(Project project, String name) {
			for (String key : dropped) {
				if (!key.startsWith("T|" + project.getId() + "|")) continue;
				Task t = tasks.findById(Long.valueOf(key.substring(key.lastIndexOf('|') + 1))).orElse(null);
				if (t == null || !t.getTaskName().equalsIgnoreCase(name)) continue;
				dropped.remove(key);
				n.restored++;
				return t;
			}
			return null;
		}

		private Subtask droppedSubtask(Task task, String name) {
			for (String key : dropped) {
				if (!key.startsWith("S|" + task.getId() + "|")) continue;
				Subtask s = subtasks.findById(Long.valueOf(key.substring(key.lastIndexOf('|') + 1))).orElse(null);
				if (s == null || !s.getSubtaskName().equalsIgnoreCase(name)) continue;
				dropped.remove(key);
				n.restored++;
				return s;
			}
			return null;
		}

		private void link(SheetMapper.Item row) {
			Client client = client(row);
			Project project = find(row);
			String[] parts = projectParts(row);
			if (project == null) {
				// Without a code or a client this is a template row ("Client/Project Name"), not a project.
				if (parts[1].isEmpty() || parts[0].isEmpty() && client == null) return;
				String state = row.get("state");
				if (!state.isEmpty() && !state.equalsIgnoreCase("Active")) return;
				project = new Project();
				project.setProjectCode(parts[0].isEmpty() ? "P-" + Integer.toHexString(low(parts[1]).hashCode()) : parts[0]);
				project.setProjectName(parts[1]);
				project.setClient(client != null ? client : unassigned());
				project.setServiceLine(serviceLine(row.get("serviceLine")));
				project.setOffice(office(row.get("location")));
				tasks.findByTaskName(defaultTaskName).ifPresent(project.getTasks()::add);
				projects.save(project);
				projectByCode.put(low(project.getProjectCode()), project);
				projectByName.putIfAbsent(low(project.getBareName()), project);
				settled.add(project.getId());
				n.newProjects++;
				n.added("project " + project.getProjectCode() + " " + project.getBareName());
			} else if (client != null && settled.add(project.getId())) {
				if (!project.getClient().getId().equals(client.getId())) {
					project.setClient(client);
					if (!row.get("serviceLine").isEmpty()) project.setServiceLine(serviceLine(row.get("serviceLine")));
					n.moved++;
				}
				// Only a source that names the client may rename: other exports spell the same project differently.
				if (!parts[1].isEmpty() && !parts[1].equals(project.getBareName())) {
					project.setProjectName(parts[1]);
					n.renamed++;
				}
			}
			if (dropped.remove("P|" + low(project.getProjectCode()))) {
				project.setArchived(false);
				n.restored++;
			}
			if (!row.get("projectId").isEmpty()) projectById.put(row.get("projectId"), project);
			held.add(low(project.getProjectCode()));
			attach(project, row);
		}

		private void attach(Project project, SheetMapper.Item row) {
			String taskName = row.get("task"), subtaskName = row.get("subtask");
			if (taskName.isEmpty()) return;
			Task task = onProject(project, taskName);
			if (task == null && (task = droppedTask(project, taskName)) != null) project.getTasks().add(task);
			if (task == null) {
				task = row.get("taskId").isEmpty() ? null : taskById.get(taskKey(row));
				if (task == null) {
					task = new Task();
					task.setTaskName(taskName);
					tasks.save(task);
				}
				project.getTasks().add(task);
				n.newTasks++;
				n.added("task " + taskName + " on " + project.getProjectCode());
			}
			if (!row.get("taskId").isEmpty()) taskById.putIfAbsent(taskKey(row), task);
			if (dropped.remove("E|" + task.getId())) task.setEnabled(true);
			items.add("T|" + project.getId() + "|" + task.getId());
			if (subtaskName.isEmpty()) return;

			Subtask subtask = inTask(task, subtaskName);
			if (subtask == null && (subtask = droppedSubtask(task, subtaskName)) != null) task.getSubtasks().add(subtask);
			UnitType unit = unit(row.get("unit"));
			Integer target = number(row.get("target"));
			if (subtask == null) {
				subtask = row.get("subtaskId").isEmpty() ? null : subtaskById.get(subtaskKey(row));
				if (subtask == null) {
					subtask = new Subtask();
					subtask.setSubtaskName(subtaskName);
					subtask.setUnitType(unit == null ? UnitType.HOURS : unit);
					subtask.setSubTaskStatus(SubTaskStatus.OPEN);
					subtask.setTargetProductivity(target == null ? 0 : target);
					subtask.setUpperBoundProductivity(0);
					subtasks.save(subtask);
					n.newSubtasks++;
					n.added("subtask " + subtaskName + " in " + taskName);
				}
				task.getSubtasks().add(subtask);
			} else if (unit != null && unit != subtask.getUnitType() || target != null && target != subtask.getTargetProductivity()) {
				if (unit != null) subtask.setUnitType(unit);
				if (target != null) subtask.setTargetProductivity(target);
				n.updatedSubtasks++;
			}
			if (!row.get("subtaskId").isEmpty()) subtaskById.putIfAbsent(subtaskKey(row), subtask);
			if (dropped.remove("D|" + subtask.getId())) {
				subtask.setEnabled(true);
				n.restored++;
			}
			items.add("S|" + task.getId() + "|" + subtask.getId());
		}

		private Client client(SheetMapper.Item row) {
			String code = row.get("clientCode"), name = row.get("client");
			if (code.isEmpty()) {
				String[] split = SheetMapper.split(name);
				code = split[0];
				name = split[1];
			}
			if (code.isEmpty() && name.isEmpty()) return null;
			if (name.isEmpty()) name = code;
			Client client = code.isEmpty() ? clientByName.get(low(name)) : clientByCode.get(key(code));
			if (client == null) {
				client = new Client();
				client.setClientCode(code.isEmpty() ? "C-" + Integer.toHexString(low(name).hashCode()) : code);
				client.setClientName(name);
				client.setListed(true);
				clients.save(client);
				clientByCode.put(key(client.getClientCode()), client);
				clientByName.putIfAbsent(low(name), client);
				n.newClients++;
				n.added("client " + name);
				named.add(key(client.getClientCode()));
			} else if (named.add(key(client.getClientCode())) && !client.getBareName().equals(name)) {
				client.setClientName(name); // the first row that names a client decides its spelling
				n.renamed++;
			}
			listed.add(key(client.getClientCode()));
			if (dropped.remove("C|" + key(client.getClientCode()))) {
				client.setArchived(false);
				n.restored++;
			}
			return client;
		}

		/** [code, name] of the row's project. */
		private String[] projectParts(SheetMapper.Item row) {
			String code = row.get("projectCode"), name = row.get("project");
			if (code.isEmpty()) {
				String[] split = SheetMapper.split(name);
				return split[0].isEmpty() && !row.get("projectId").isEmpty() && !name.isEmpty()
						? new String[] { row.get("projectId"), name } : split;
			}
			return new String[] { code, name };
		}

		private Project find(SheetMapper.Item row) {
			if (!row.get("projectId").isEmpty() && projectById.containsKey(row.get("projectId"))) return projectById.get(row.get("projectId"));
			String[] parts = projectParts(row);
			Project p = parts[0].isEmpty() ? null : projectByCode.get(low(parts[0]));
			return p != null || !parts[0].isEmpty() ? p : projectByName.get(low(parts[1]));
		}

		private Client unassigned() {
			return clientByCode.computeIfAbsent(key(UNASSIGNED), k -> {
				Client c = new Client();
				c.setClientCode(UNASSIGNED);
				c.setClientName("PMP migration (client to be assigned)");
				return clients.save(c);
			});
		}

		/** Every task and subtask name in the source is offered in the "Set up" name lists. */
		private void saveNames(SheetMapper.Content content) {
			Map<String, String> task = new LinkedHashMap<>(), subtask = new LinkedHashMap<>();
			for (List<SheetMapper.Item> rows : List.of(content.linked(), content.names())) {
				for (SheetMapper.Item row : rows) {
					if (!row.get("task").isEmpty()) task.putIfAbsent(low(row.get("task")), row.get("task"));
					if (!row.get("subtask").isEmpty()) subtask.putIfAbsent(low(row.get("subtask")), row.get("subtask"));
				}
			}
			task.keySet().forEach(k -> items.add("N|" + k));
			subtask.keySet().forEach(k -> items.add("U|" + k));
			taskNames.findAll().forEach(x -> task.remove(low(x.getName())));
			subtaskNames.findAll().forEach(x -> subtask.remove(low(x.getName())));
			taskNames.saveAll(task.values().stream().map(TaskNameOption::new).toList());
			subtaskNames.saveAll(subtask.values().stream().map(SubtaskNameOption::new).toList());
			n.newNames = task.size() + subtask.size();
		}
	}

	private static Set<String> missing(Set<String> before, Set<String> now, Set<String> elsewhere) {
		Set<String> out = new java.util.LinkedHashSet<>(before);
		out.removeAll(now);
		out.removeAll(elsewhere);
		return out;
	}

	private static boolean tooMany(Set<String> gone, Set<String> before) {
		return gone.size() > 20 && gone.size() * 2 > before.size();
	}

	private static Set<String> lines(String text) {
		Set<String> out = new java.util.LinkedHashSet<>(text == null ? List.of() : List.of(text.split("\n")));
		out.remove("");
		return out;
	}

	private static Task onProject(Project p, String name) {
		return p.getTasks().stream().filter(t -> t.getTaskName().equalsIgnoreCase(name)).findFirst().orElse(null);
	}

	private static Subtask inTask(Task t, String name) {
		return t.getSubtasks().stream().filter(s -> s.getSubtaskName().equalsIgnoreCase(name)).findFirst().orElse(null);
	}

	private static String taskKey(SheetMapper.Item row) {
		return row.get("taskId") + "|" + low(row.get("task"));
	}

	private static String subtaskKey(SheetMapper.Item row) {
		return row.get("subtaskId") + "|" + taskKey(row) + "|" + low(row.get("subtask"));
	}

	private static String low(String s) {
		return s.toLowerCase(Locale.ROOT);
	}

	/** Client codes match with or without leading zeros ("0219" is "219"). */
	private static String key(String code) {
		return code == null ? "" : low(code.trim()).replaceFirst("^0+(?=.)", "");
	}

	private static Integer number(String v) {
		try {
			return v.isEmpty() ? null : Math.max(0, new java.math.BigDecimal(v).intValue());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static UnitType unit(String v) {
		for (UnitType u : UnitType.values())
			if (u.name().equalsIgnoreCase(v.trim())) return u;
		return null;
	}

	private static Office office(String v) {
		for (Office o : Office.values())
			if (o.name().equalsIgnoreCase(v.trim())) return o;
		return Office.OTHER;
	}

	private static ServiceLine serviceLine(String text) {
		String s = low(text);
		if (s.contains("digiti")) return ServiceLine.DIGITIZATION;
		if (s.contains("adaptive")) return ServiceLine.ADAPTIVE;
		if (s.contains("cloud")) return ServiceLine.CLOUD_COMPUTING;
		if (s.contains("collection")) return ServiceLine.DATA_COLLECTION_AND_ANALYTICS;
		if (s.contains("autonomy")) return ServiceLine.AUTONOMY;
		if (s.contains("data services")) return ServiceLine.DATA_SERVICES;
		return ServiceLine.OTHER_SERVICES;
	}
}
