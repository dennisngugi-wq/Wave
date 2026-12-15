package ddd.wave.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.AppSetting;

public interface AppSettingRepository extends JpaRepository<AppSetting, String> {
	List<AppSetting> findByKeyStartingWith(String prefix);
}
