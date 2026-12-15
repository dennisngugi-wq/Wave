package ddd.wave.entity;

import java.util.ArrayList;
import java.util.List;

import ddd.wave.bind.ClientForm;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;

@Entity
public class Client {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true)
	private String clientCode;

	@Column(nullable = false)
	private String clientName;

	@OneToMany(mappedBy = "client", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<Project> projects=new ArrayList<>();
	
	@Column(nullable = false)
	private boolean archived = false;

	@Column(name = "approval", length = 16)
	private String approval;

	public String getApproval() {
		return approval;
	}

	public void setApproval(String approval) {
		this.approval = approval;
	}

	public boolean isAwaitingApproval() {
		return "PENDING".equals(approval);
	}

	// Constructors
	public Client() {
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Client(String clientName, String clientId, String email, String companyName) {
		this.clientName = clientName;
	}

	public String getClientName() {
		return clientName;
	}

	public void setClientName(String clientName) {
		this.clientName = clientName;
	}

	public List<Project> getProjects() {
		return projects;
	}

	public void setProjects(List<Project> projects) {
		this.projects = projects;
	}

	public String getClientCode() {
		return clientCode;
	}

	public void setClientCode(String clientCode) {
		this.clientCode = clientCode;
	}

	public ClientForm toClientForm() {

		ClientForm clientForm = new ClientForm();
		clientForm.setClientName(this.clientName);
		clientForm.setId(getId());
		clientForm.setClientCode(clientCode);
		return clientForm;
	}
	
	public boolean isArchived() {
	    return archived;
	}

	public void setArchived(boolean archived) {
	    this.archived = archived;
	}
}
