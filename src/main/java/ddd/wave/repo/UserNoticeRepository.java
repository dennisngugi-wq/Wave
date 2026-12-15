package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import ddd.wave.entity.UserNotice;

public interface UserNoticeRepository extends JpaRepository<UserNotice, Long> {
	List<UserNotice> findTop200ByUserIdOrderByCreatedAtDesc(Long userId);

	List<UserNotice> findTop10ByUserIdAndReadAtIsNullOrderByCreatedAtDesc(Long userId);

	long countByUserIdAndReadAtIsNull(Long userId);

	@Query("select n from UserNotice n where (n.id = :root or n.threadId = :root) and (n.userId = :me or n.fromUserId = :me) order by n.createdAt, n.id")
	List<UserNotice> thread(@Param("root") Long root, @Param("me") Long me);

	List<UserNotice> findTop1000ByFromUserIdOrderByCreatedAtDescIdAsc(Long fromUserId);

	/** Everything this person received or wrote, newest first (the conversation list). */
	@Query("select n from UserNotice n where n.userId = :me or n.fromUserId = :me order by n.createdAt desc, n.id desc")
	List<UserNotice> involving(@Param("me") Long me, org.springframework.data.domain.Pageable page);

	/** One conversation: between me and another person (other = null: WAVE's own updates to me). */
	@Query("select n from UserNotice n where ((n.userId = :me and n.fromUserId = :other) or (n.userId = :other and n.fromUserId = :me)) order by n.createdAt, n.id")
	List<UserNotice> between(@Param("me") Long me, @Param("other") Long other);

	@Query("select n from UserNotice n where n.userId = :me and n.fromUserId is null order by n.createdAt, n.id")
	List<UserNotice> updatesFor(@Param("me") Long me);

	@Modifying
	@org.springframework.transaction.annotation.Transactional
	@Query("update UserNotice n set n.deliveredAt = CURRENT_TIMESTAMP where n.userId = :userId and n.deliveredAt is null")
	int markDelivered(@Param("userId") Long userId);

	@Modifying
	@Query("update UserNotice n set n.readAt = CURRENT_TIMESTAMP, n.deliveredAt = coalesce(n.deliveredAt, CURRENT_TIMESTAMP) where n.userId = :userId and n.readAt is null")
	int markAllRead(@Param("userId") Long userId);
}
