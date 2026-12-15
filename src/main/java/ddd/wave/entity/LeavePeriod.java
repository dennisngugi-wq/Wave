package ddd.wave.entity;

import java.time.LocalDate;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** Time a person is away. No work can be entered for those days; a supervisor or admin can resume them early. */
@Entity
public class LeavePeriod {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	@JoinColumn(name = "employee_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private Employee employee;

	private Long subtaskId;
	private String leaveType;
	private LocalDate fromDate;
	/** Last day away, inclusive. Before fromDate when the leave was cancelled. */
	private LocalDate toDate;
	private LocalDate returnedOn;
	private String returnedBy;

	protected LeavePeriod() {
	}

	public LeavePeriod(Employee employee, Long subtaskId, String leaveType, LocalDate fromDate, LocalDate toDate) {
		this.employee = employee;
		this.subtaskId = subtaskId;
		this.leaveType = leaveType;
		this.fromDate = fromDate;
		this.toDate = toDate;
	}

	/** Away on this day: from the first day to the last, unless a supervisor or admin resumed them earlier. */
	public boolean covers(LocalDate day) {
		return day != null && !day.isBefore(fromDate) && !day.isAfter(toDate);
	}

	/** Listed on the On leave page: away now or starting later, and not resumed. */
	public boolean isOpen(LocalDate today) {
		return !toDate.isBefore(fromDate) && !toDate.isBefore(today);
	}

	public void markReturned(LocalDate day, String by) {
		toDate = day.minusDays(1);
		returnedOn = day;
		returnedBy = by;
	}

	public Long getId() { return id; }
	public Employee getEmployee() { return employee; }
	public Long getSubtaskId() { return subtaskId; }
	public String getLeaveType() { return leaveType; }
	public LocalDate getFromDate() { return fromDate; }
	public LocalDate getToDate() { return toDate; }
	public LocalDate getBackOn() { return ddd.wave.config.CompanyActivity.nextWorkingDay(toDate, employee == null ? null : employee.getOffice()); }
}
