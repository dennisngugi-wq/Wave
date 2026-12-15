package ddd.wave.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.PublicHoliday;
import ddd.wave.repo.PublicHolidayRepository;
import ddd.wave.util.Office;

/** Keeps the public holidays in the table and the list leave uses (see CompanyActivity) in step. */
@Service
public class PublicHolidays {

	private final PublicHolidayRepository repo;

	public PublicHolidays(PublicHolidayRepository repo) {
		this.repo = repo;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void reload() {
		CompanyActivity.setHolidays(repo.findAll());
	}

	public List<PublicHoliday> all() {
		return repo.findAllByOrderByDateAsc();
	}

	/** Adds a holiday (office null = every office). Returns an error text, or null when saved. */
	public String add(LocalDate date, String name, Office office) {
		if (date == null) return "Choose the date.";
		if (name == null || name.isBlank()) return "Give the holiday a name.";
		if (all().stream().anyMatch(h -> h.getDate().equals(date) && h.getOffice() == office))
			return "That day is already a holiday" + (office == null ? "" : " for " + office) + ".";
		repo.save(new PublicHoliday(date, name.trim(), office));
		reload();
		return null;
	}

	public void delete(Long id) {
		repo.deleteById(id);
		reload();
	}
}
