package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.UserRestriction;

public interface UserRestrictionRepository extends JpaRepository<UserRestriction, Long> {
	List<UserRestriction> findByUserId(long userId);
}
