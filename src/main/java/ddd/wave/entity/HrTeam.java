package ddd.wave.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** HR: sees the staff directory (all offices), read only. */
@Entity
@DiscriminatorValue("HrTeam")
public class HrTeam extends User {
}
