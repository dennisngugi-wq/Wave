package ddd.wave.backgroundtasks;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import ddd.wave.entity.Productivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;

/** The "Project ID" and "Project Name" cells of a report row. */
final class ReportProjects {

	private ReportProjects() {
	}

	/** {ids, names} of the projects the entries were logged on; with none to go by, of every project of the subtask. */
	static String[] of(Subtask subtask, Collection<Productivity> entries) {
		List<Project> all = subtask.getTasks().stream().flatMap(t -> t.getProjects().stream()).distinct()
				.sorted(Comparator.comparing(Project::getId)).toList();
		Set<Long> logged = entries.stream().map(Productivity::getProjectId).filter(Objects::nonNull).collect(Collectors.toSet());
		List<Project> used = all.stream().filter(p -> logged.contains(p.getId())).toList();
		if (used.isEmpty()) used = all;
		// downtime and the like belong to every project: listing them all would say nothing
		if (used.size() > 3) return new String[] { "-", "Shared by " + used.size() + " projects" };
		return new String[] { used.stream().map(ReportProjects::id).collect(Collectors.joining(", ")),
				used.stream().map(ReportProjects::name).collect(Collectors.joining(", ")) };
	}

	/** "P-..." codes are made up by WAVE and mean nothing to a reader. */
	private static String id(Project p) {
		String code = p.getProjectCode();
		return code == null || code.startsWith("P-") ? "-" : code;
	}

	private static String name(Project p) {
		String name = p.getBareName() == null ? "" : p.getBareName();
		String code = p.getProjectCode();
		if (code != null && name.startsWith(code + " ")) name = name.substring(code.length()).replaceFirst("^[\\s\\-\u2013:]+", "");
		return name;
	}
}
