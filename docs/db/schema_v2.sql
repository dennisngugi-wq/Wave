-- WAVE schema v2 (PROPOSAL). Run only on a new, empty database.
-- Chain: client -> project -> project_task -> project_subtask -> productivity

CREATE TABLE classification (classification_id INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(60) NOT NULL UNIQUE);
CREATE TABLE work_state     (work_state_id     INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(60) NOT NULL UNIQUE);

-- Master lists: each name is stored once
CREATE TABLE task    (task_id    INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(200) NOT NULL UNIQUE);
CREATE TABLE subtask (subtask_id INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(200) NOT NULL UNIQUE);
-- Which subtasks are allowed under which task, and how that pair is classified
CREATE TABLE task_subtask (
  task_id INT NOT NULL, subtask_id INT NOT NULL,
  classification_id INT NOT NULL, work_state_id INT NOT NULL,
  PRIMARY KEY (task_id, subtask_id),
  FOREIGN KEY (task_id) REFERENCES task(task_id),
  FOREIGN KEY (subtask_id) REFERENCES subtask(subtask_id),
  FOREIGN KEY (classification_id) REFERENCES classification(classification_id),
  FOREIGN KEY (work_state_id) REFERENCES work_state(work_state_id));

CREATE TABLE client (client_id INT AUTO_INCREMENT PRIMARY KEY, client_code VARCHAR(30) NOT NULL UNIQUE,
  name VARCHAR(200) NOT NULL, archived BOOLEAN NOT NULL DEFAULT FALSE);
CREATE TABLE project (
  project_id INT AUTO_INCREMENT PRIMARY KEY, client_id INT NOT NULL,
  project_code VARCHAR(30) NOT NULL UNIQUE, name VARCHAR(250) NOT NULL,
  legacy_project_id INT NULL UNIQUE,            -- id in the old PMP system
  office VARCHAR(10) NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  FOREIGN KEY (client_id) REFERENCES client(client_id));

CREATE TABLE project_task (
  project_task_id INT AUTO_INCREMENT PRIMARY KEY, project_id INT NOT NULL, task_id INT NOT NULL,
  UNIQUE (project_id, task_id), UNIQUE (project_task_id, task_id),
  FOREIGN KEY (project_id) REFERENCES project(project_id),
  FOREIGN KEY (task_id) REFERENCES task(task_id));
CREATE TABLE project_subtask (
  project_subtask_id INT AUTO_INCREMENT PRIMARY KEY,
  project_task_id INT NOT NULL, task_id INT NOT NULL, subtask_id INT NOT NULL,
  unit_type VARCHAR(30), target INT, upper_bound INT, status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
  UNIQUE (project_task_id, subtask_id),
  -- task_id must match the parent row, and the pair must exist in the master list
  FOREIGN KEY (project_task_id, task_id) REFERENCES project_task(project_task_id, task_id),
  FOREIGN KEY (task_id, subtask_id) REFERENCES task_subtask(task_id, subtask_id));

CREATE TABLE app_user (user_id BIGINT AUTO_INCREMENT PRIMARY KEY, staff_id VARCHAR(40) NOT NULL UNIQUE,
  full_name VARCHAR(150) NOT NULL, email VARCHAR(150) UNIQUE, role VARCHAR(30) NOT NULL);

CREATE TABLE project_task_manager (project_task_id INT NOT NULL, user_id BIGINT NOT NULL,
  PRIMARY KEY (project_task_id, user_id),
  FOREIGN KEY (project_task_id) REFERENCES project_task(project_task_id),
  FOREIGN KEY (user_id) REFERENCES app_user(user_id));
CREATE TABLE project_subtask_member (project_subtask_id INT NOT NULL, user_id BIGINT NOT NULL,
  member_role ENUM('SUPERVISOR','EMPLOYEE') NOT NULL,
  PRIMARY KEY (project_subtask_id, user_id, member_role),
  FOREIGN KEY (project_subtask_id) REFERENCES project_subtask(project_subtask_id),
  FOREIGN KEY (user_id) REFERENCES app_user(user_id));

-- One key is enough: project, task, subtask and client all follow from it
CREATE TABLE productivity (
  productivity_id BIGINT AUTO_INCREMENT PRIMARY KEY, project_subtask_id INT NOT NULL, user_id BIGINT NOT NULL,
  work_date DATE NOT NULL, start_time TIME, end_time TIME, units_completed INT NOT NULL DEFAULT 0, notes VARCHAR(1000),
  FOREIGN KEY (project_subtask_id) REFERENCES project_subtask(project_subtask_id),
  FOREIGN KEY (user_id) REFERENCES app_user(user_id),
  INDEX (work_date));

-- The whole tree, readable
CREATE VIEW v_work_tree AS
SELECT c.name client, p.project_code, p.name project, t.name task, s.name subtask,
       CONCAT(p.project_code,'/T',t.task_id,'/S',s.subtask_id) work_code,
       cl.name classification, w.name work_state, ps.project_subtask_id
FROM project_subtask ps
JOIN project_task pt ON pt.project_task_id = ps.project_task_id
JOIN project p ON p.project_id = pt.project_id
JOIN client c ON c.client_id = p.client_id
JOIN task t ON t.task_id = ps.task_id
JOIN subtask s ON s.subtask_id = ps.subtask_id
JOIN task_subtask ts ON ts.task_id = ps.task_id AND ts.subtask_id = ps.subtask_id
JOIN classification cl ON cl.classification_id = ts.classification_id
JOIN work_state w ON w.work_state_id = ts.work_state_id;
