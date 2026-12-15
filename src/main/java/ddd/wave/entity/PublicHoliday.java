package ddd.wave.entity;

import java.time.LocalDate;

import ddd.wave.util.Office;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** A day off for everyone in an office (or in every office when office is empty): leave does not count it. */
@Entity
public class PublicHoliday {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private LocalDate date;

	@Column(nullable = false)
	private String name;

	/** Null = every office. */
	@Enumerated(EnumType.STRING)
	private Office office;

	protected PublicHoliday() {
	}

	public PublicHoliday(LocalDate date, String name, Office office) {
		this.date = date;
		this.name = name;
		this.office = office;
	}

	public Long getId() { return id; }
	public LocalDate getDate() { return date; }
	public String getName() { return name; }
	public Office getOffice() { return office; }
}
