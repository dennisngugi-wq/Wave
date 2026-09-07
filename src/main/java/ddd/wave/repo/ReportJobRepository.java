package ddd.wave.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.ReportJob;

public interface ReportJobRepository extends JpaRepository<ReportJob, Long> {

}
