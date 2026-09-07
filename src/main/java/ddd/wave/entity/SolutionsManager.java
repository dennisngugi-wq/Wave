package ddd.wave.entity;

import ddd.wave.bind.SolutionsManagerForm;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class SolutionsManager extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	public SolutionsManagerForm toSolutionsManagerForm() {

		SolutionsManagerForm solutionsManagerForm = new SolutionsManagerForm();
		solutionsManagerForm.setFullName(getFullName());
		solutionsManagerForm.setEmail(getEmail());
		solutionsManagerForm.setUsername(getUsername());
		solutionsManagerForm.setId(getId());
		return solutionsManagerForm;
	}
}
