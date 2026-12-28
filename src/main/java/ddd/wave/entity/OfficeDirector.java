package ddd.wave.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** Sees the projects and people of their own office, read only. The office is the account's own office. */
@Entity
@DiscriminatorValue("OfficeDirector")
public class OfficeDirector extends User {
}
