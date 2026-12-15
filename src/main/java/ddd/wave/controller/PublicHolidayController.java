package ddd.wave.controller;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.service.PublicHolidays;
import ddd.wave.util.Office;

/** Admins list the public holidays that leave skips (secured with the other /admin pages). */
@Controller
public class PublicHolidayController {

	private final PublicHolidays holidays;

	public PublicHolidayController(PublicHolidays holidays) {
		this.holidays = holidays;
	}

	@GetMapping("/admin/public-holidays")
	public String page(Model model) {
		model.addAttribute("holidays", holidays.all());
		model.addAttribute("offices", Office.values());
		model.addAttribute("today", LocalDate.now());
		return "admin-public-holidays";
	}

	@PostMapping("/admin/public-holidays")
	public String add(@RequestParam String date, @RequestParam String name, @RequestParam(required = false) String office,
			RedirectAttributes ra) {
		LocalDate day;
		try {
			day = LocalDate.parse(date);
		} catch (DateTimeParseException e) {
			ra.addFlashAttribute("holError", "Choose the date.");
			return "redirect:/admin/public-holidays";
		}
		Office o = null;
		if (office != null && !office.isBlank()) {
			try {
				o = Office.valueOf(office);
			} catch (IllegalArgumentException e) {
				ra.addFlashAttribute("holError", "Unknown office.");
				return "redirect:/admin/public-holidays";
			}
		}
		String problem = holidays.add(day, name, o);
		if (problem != null) ra.addFlashAttribute("holError", problem);
		else ra.addFlashAttribute("holNotice", name.trim() + " (" + day + ") was added. Leave no longer counts that day.");
		return "redirect:/admin/public-holidays";
	}

	@PostMapping("/admin/public-holidays/{id}/delete")
	public String delete(@PathVariable Long id, RedirectAttributes ra) {
		holidays.delete(id);
		ra.addFlashAttribute("holNotice", "The holiday was removed.");
		return "redirect:/admin/public-holidays";
	}
}
