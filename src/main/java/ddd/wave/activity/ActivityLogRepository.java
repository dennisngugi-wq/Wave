package ddd.wave.activity;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {

	@Query("select a from ActivityLog a where a.at >= :from and a.at < :to and (:result = '' or (:result = 'ok' and a.ok = true) "
			+ "or (:result = 'failed' and a.ok = false)) and (:user = '' or a.username = :user) and (:action = '' or a.action = :action) "
			+ "and (:q = '' or lower(a.username) like concat('%', :q, '%') or lower(a.action) like concat('%', :q, '%') "
			+ "or lower(a.detail) like concat('%', :q, '%') or a.ip like concat('%', :q, '%') or lower(a.device) like concat('%', :q, '%')) "
			+ "and (:everyone = true or a.username in :names) "
			+ "and (:ip = '' or a.ip = :ip) and (:role = '' or a.username in (select u.username from User u join u.roles r where r.name = :role)) "
			+ "order by a.id desc")
	Page<ActivityLog> search(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to, @Param("q") String q,
			@Param("user") String user, @Param("action") String action, @Param("result") String result, @Param("ip") String ip, @Param("role") String role, @Param("everyone") boolean everyone, @Param("names") java.util.Collection<String> names, Pageable page);

	@Query("select distinct a.ip from ActivityLog a where a.ip is not null and (:everyone = true or a.username in :names) order by a.ip")
	java.util.List<String> addresses(@Param("everyone") boolean everyone, @Param("names") java.util.Collection<String> names);

	@Query("select u.username from User u where u.office = :office")
	java.util.List<String> usersOf(@Param("office") ddd.wave.util.Office office);

	@Query("select u.username from User u where u.office is null")
	java.util.List<String> usersWithoutOffice();

	@Query("select u.username, u.office from User u where u.username in :names")
	java.util.List<Object[]> officesOf(@Param("names") java.util.Collection<String> names);

	@Query("select u.username, r.name from User u join u.roles r where u.username in :names")
	java.util.List<Object[]> rolesOf(@Param("names") java.util.Collection<String> names);

	@Query("select distinct a.username from ActivityLog a where a.username is not null and (:everyone = true or a.username in :names) order by a.username")
	java.util.List<String> usernames(@Param("everyone") boolean everyone, @Param("names") java.util.Collection<String> names);

	@Query("select distinct a.action from ActivityLog a where a.action is not null and (:everyone = true or a.username in :names) order by a.action")
	java.util.List<String> actions(@Param("everyone") boolean everyone, @Param("names") java.util.Collection<String> names);

	long countByAtBefore(LocalDateTime before);

	@Modifying
	@Query("delete from ActivityLog a where a.at < :before")
	int deleteOlderThan(@Param("before") LocalDateTime before);
}
