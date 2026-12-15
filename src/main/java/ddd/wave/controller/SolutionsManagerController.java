package ddd.wave.controller;

import ddd.wave.config.FormErrors;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import ddd.wave.bind.SetTargetForm;
import ddd.wave.bind.SetTargetLevelForm;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.TargetLevel;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TargetLevelRepository;

@Controller
public class SolutionsManagerController {

	@Autowired
	SubtaskRepository subtaskRepository;
	@Autowired
	TargetLevelRepository targetLevelRepository;

	@Value("#{'${wave.default.subtaskNames}'.split(',')}")
	private List<String> defaultSubtaskNames;

	@Value("#{'${wave.default.taskNames}'.split(',')}")
	private List<String> defaultTaskNames;

	@GetMapping("/solutions-manager/panel")
	public String adminPanel() {

		return "solutions-manager-panel";
	}

	@GetMapping("/solutions-manager/set-target")
	public String solutionsManagerSetTarget(Model model) {

		SetTargetForm setTargetForm = new SetTargetForm();
		model.addAttribute("setTargetForm", setTargetForm);
		model.addAttribute("defaultTaskNames", defaultTaskNames);
		model.addAttribute("defaultSubtaskNames", defaultSubtaskNames);
		return "solutions-manager-set-target";
	}

	@PostMapping("/solutions-manager/set-target")
	public String submitProductivity(@ModelAttribute SetTargetForm setTargetForm, Model model) {

		Long selectedSubtaskId = setTargetForm.getSelectedSubtaskId();
		int target = setTargetForm.getTarget();
		int upperBound = setTargetForm.getUpperBound();

		if (upperBound <= target) {
			return FormErrors.back("upperBound", "The upper bound must be greater than the target.");
		}

		if (selectedSubtaskId != null) {
			Optional<Subtask> subtaskOp = subtaskRepository.findById(selectedSubtaskId);

			if (subtaskOp.isPresent()) {
				Subtask subtask = subtaskOp.get();
				subtask.setTargetProductivity(target);
				subtask.setUpperBoundProductivity(upperBound);
				subtaskRepository.save(subtask);

				model.addAttribute("message", "A new target and upper bound set for subtask");
				return "success";
			}
		}

		return FormErrors.back("selectedSubtaskId", "Select a subtask. The new targets were not set.");
	}
	
	@GetMapping("/solutions-manager/set-target-levels")
	public String solutionsManagerSetTargetLevel(Model model) {
	    SetTargetLevelForm form = new SetTargetLevelForm();

	    targetLevelRepository.findAll().forEach(level -> {
	        switch (level.getLevelName()) {
	            case "VERY_HIGH" -> form.setVeryHigh(level.getTarget());
	            case "HIGH" -> form.setHigh(level.getTarget());
	            case "MEDIUM" -> form.setMedium(level.getTarget());
	            case "LOW" -> form.setLow(level.getTarget());
	            case "VERY_LOW" -> form.setVeryLow(level.getTarget());
	        }
	    });

	    model.addAttribute("setTargetLevelForm", form);
	    return "solutions-manager-set-levels-target";
	}

	
	@PostMapping("/solutions-manager/set-target-levels")
	public String updateTargetLevels(@ModelAttribute SetTargetLevelForm form, Model model) {

	    Map<String, Integer> levelMap = Map.of(
	        "VERY_HIGH", form.getVeryHigh(),
	        "HIGH", form.getHigh(),
	        "MEDIUM", form.getMedium(),
	        "LOW", form.getLow(),
	        "VERY_LOW", form.getVeryLow()
	    );

	    // Update or create target levels
	    for (Map.Entry<String, Integer> entry : levelMap.entrySet()) {
	        String levelName = entry.getKey();
	        int newTarget = entry.getValue();

	        TargetLevel targetLevel = targetLevelRepository
	            .findByLevelName(levelName)
	            .orElse(new TargetLevel());

	        targetLevel.setLevelName(levelName);
	        targetLevel.setTarget(newTarget);
	        targetLevelRepository.save(targetLevel);
	    }

	    // Apply new targets to subtasks
	    List<Subtask> managedSubtasks = subtaskRepository.findByIsTargetsManagedTrue();

	    for (Subtask subtask : managedSubtasks) {
	        String level = subtask.getTargetLevel();
	        if (levelMap.containsKey(level)) {
	            subtask.setTargetProductivity(levelMap.get(level));
	        }
	    }

	    subtaskRepository.saveAll(managedSubtasks);

	    model.addAttribute("message", "Targets updated for all managed subtasks.");
	    return "success";
	}
}
