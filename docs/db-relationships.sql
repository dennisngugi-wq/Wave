-- Adds 7 missing relationships. Run once, after a database backup.
-- None of them blocks a delete: temporary rows go with their owner, optional links are cleared.
ALTER TABLE live_session
  ADD CONSTRAINT fk_live_session_employee FOREIGN KEY (employee_id) REFERENCES `user`(id) ON DELETE CASCADE,
  ADD CONSTRAINT fk_live_session_project  FOREIGN KEY (project_id)  REFERENCES project(id) ON DELETE SET NULL,
  ADD CONSTRAINT fk_live_session_task     FOREIGN KEY (task_id)     REFERENCES task(id)    ON DELETE SET NULL,
  ADD CONSTRAINT fk_live_session_subtask  FOREIGN KEY (subtask_id)  REFERENCES subtask(id) ON DELETE SET NULL;
ALTER TABLE user_restriction
  ADD CONSTRAINT fk_user_restriction_user FOREIGN KEY (user_id) REFERENCES `user`(id) ON DELETE CASCADE;
ALTER TABLE leave_period
  ADD CONSTRAINT fk_leave_period_subtask FOREIGN KEY (subtask_id) REFERENCES subtask(id) ON DELETE SET NULL;
ALTER TABLE report_jobs
  ADD CONSTRAINT fk_report_jobs_subtask FOREIGN KEY (subtask_id) REFERENCES subtask(id) ON DELETE SET NULL;
