package ddd.wave.entity;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;

@Entity
public class Employee extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToMany(mappedBy = "employees")
	private List<Subtask> subtasks=new ArrayList<>();

	// Constructors
	public Employee() {
	}

	@OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<Productivity> productivityRecords;

	public List<Productivity> getProductivityRecords() {
		return productivityRecords;
	}

	public void setProductivityRecords(List<Productivity> productivityRecords) {
		this.productivityRecords = productivityRecords;
	}

	public List<Subtask> getSubtasks() {  
		return subtasks;
	}

	public void setSubtasks(List<Subtask> subtasks) {   
		this.subtasks = subtasks;
	}
}