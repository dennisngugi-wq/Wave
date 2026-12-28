package ddd.wave.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** A person at a client company: sees only that client's projects, read only. */
@Entity
@DiscriminatorValue("ClientUser")
public class ClientUser extends User {

	@ManyToOne
	@JoinColumn(name = "client_user_client_id")
	private Client client;

	public Client getClient() { return client; }
	public void setClient(Client client) { this.client = client; }
}
