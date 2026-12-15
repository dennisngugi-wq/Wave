package ddd.wave.config;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ddd.wave.entity.SubtaskNameOption;
import ddd.wave.entity.TaskNameOption;
import ddd.wave.repo.SubtaskNameOptionRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskNameOptionRepository;
import ddd.wave.repo.TaskRepository;

/**
 * Add Task / Add Subtask need at least one name option. When the option lists are empty (new or
 * migrated database) fill them from the names already used by existing tasks/subtasks plus the
 * configured defaults, so admins are never stuck. Only runs while a list is empty.
 */
@Configuration
public class NameOptionSeeder {

	@Value("#{'${wave.default.taskNames:}'.split(',')}")
	private List<String> defaultTaskNames;

	@Value("#{'${wave.default.subtaskNames:}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@Bean
	public CommandLineRunner seedNameOptions(TaskNameOptionRepository taskNames, SubtaskNameOptionRepository subtaskNames,
			TaskRepository tasks, SubtaskRepository subtasks) {
		return args -> {
			if (taskNames.count() == 0) {
				Set<String> names = new LinkedHashSet<>();
				defaultTaskNames.forEach(n -> add(names, n));
				tasks.findAll().forEach(t -> add(names, t.getTaskName()));
				for (String n : names) {
					TaskNameOption o = new TaskNameOption();
					o.setName(n);
					taskNames.save(o);
				}
				System.out.println("Seeded " + names.size() + " task name option(s).");
			}
			if (subtaskNames.count() == 0) {
				Set<String> names = new LinkedHashSet<>();
				defaultSubtaskNames.forEach(n -> add(names, n));
				subtasks.findAll().forEach(s -> add(names, s.getSubtaskName()));
				for (String n : names) {
					SubtaskNameOption o = new SubtaskNameOption();
					o.setName(n);
					subtaskNames.save(o);
				}
				System.out.println("Seeded " + names.size() + " subtask name option(s).");
			}
		};
	}

	private static void add(Set<String> set, String name) {
		if (name != null && !name.isBlank()) {
			set.add(name.trim());
		}
	}
}
