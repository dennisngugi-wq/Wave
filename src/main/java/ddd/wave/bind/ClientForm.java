package ddd.wave.bind;

import ddd.wave.entity.Client;

public class ClientForm {

	private String clientName;
	private Long id;
	private String clientCode;

	public String getClientName() {
		return clientName;
	}

	public Long getId() {
		return id;
	}

	public void setClientName(String clientName) {
		this.clientName = clientName;
	}

	// Method to map this form to a Client Entity
	public Client toClient() {
		Client client = new Client();
		client.setClientName(this.clientName);
		client.setClientCode(this.clientCode);

		if (this.id != null)
			client.setId(this.id);
		return client;
	}

	public void setId(Long id) {
		this.id = id;

	}

	public void setClientCode(String clientCode) {
		this.clientCode=clientCode;
		
	}

	public String getClientCode() {
		return clientCode;
	}
	
	
}
