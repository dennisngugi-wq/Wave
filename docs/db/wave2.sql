-- WAVE2: the database with clear relationships.
--
-- Builds a separate database, wave2, and fills it from the app's database, wave.
-- wave is only READ. The app does not use wave2.
-- Safe to run again: it deletes and rebuilds wave2 (anything typed into wave2 is lost).
--
--   docker exec -i wave-mysql mysql -uroot -p < docs/db/wave2.sql
--
-- The chain (each arrow is one foreign key, "many to one"):
--   subtask -> task -> project -> client
-- People:
--   app_user -> user_type
--   project_manager / supervisor / employee  are app_users of that type
--   manager_task (manager-task), supervisor_subtask, employee_subtask say who works where

DROP DATABASE IF EXISTS wave2;
CREATE DATABASE wave2 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE wave2;

-- ---------------------------------------------------------------- people
CREATE TABLE user_type (
  user_type_id INT PRIMARY KEY,
  name VARCHAR(31) NOT NULL UNIQUE);

CREATE TABLE app_user (                       -- passwords are deliberately not copied
  user_id BIGINT PRIMARY KEY,
  user_type_id INT NOT NULL,
  staff_id VARCHAR(255),
  full_name VARCHAR(255),
  email VARCHAR(255),
  is_active BOOLEAN NOT NULL,
  archived BOOLEAN NOT NULL,
  UNIQUE (user_id, user_type_id),             -- lets the three tables below check the type
  CONSTRAINT fk_app_user_user_type_id FOREIGN KEY (user_type_id) REFERENCES user_type(user_type_id));

-- Each of these only accepts a user of the matching type.
CREATE TABLE project_manager (
  user_id BIGINT PRIMARY KEY,
  user_type_id INT NOT NULL DEFAULT 3 CHECK (user_type_id = 3),
  CONSTRAINT fk_project_manager_user_id FOREIGN KEY (user_id, user_type_id) REFERENCES app_user(user_id, user_type_id));
CREATE TABLE supervisor (
  user_id BIGINT PRIMARY KEY,
  user_type_id INT NOT NULL DEFAULT 4 CHECK (user_type_id = 4),
  CONSTRAINT fk_supervisor_user_id FOREIGN KEY (user_id, user_type_id) REFERENCES app_user(user_id, user_type_id));
CREATE TABLE employee (
  user_id BIGINT PRIMARY KEY,
  user_type_id INT NOT NULL DEFAULT 5 CHECK (user_type_id = 5),
  CONSTRAINT fk_employee_user_id FOREIGN KEY (user_id, user_type_id) REFERENCES app_user(user_id, user_type_id));

-- ---------------------------------------------------------------- work
CREATE TABLE client (
  client_id BIGINT PRIMARY KEY,
  client_code VARCHAR(255),
  client_name VARCHAR(255),
  archived BOOLEAN NOT NULL);

CREATE TABLE project (
  project_id BIGINT PRIMARY KEY,
  client_id BIGINT NOT NULL,
  project_code VARCHAR(255),
  project_name VARCHAR(255),
  office VARCHAR(20),
  service_line VARCHAR(40),
  status VARCHAR(10),
  archived BOOLEAN NOT NULL,
  CONSTRAINT fk_project_client_id FOREIGN KEY (client_id) REFERENCES client(client_id));

CREATE TABLE task (
  task_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  project_id BIGINT NOT NULL,                 -- a task belongs to ONE project
  task_name VARCHAR(255),
  app_task_id BIGINT NOT NULL,                -- id in the wave database
  UNIQUE (project_id, app_task_id),
  CONSTRAINT fk_task_project_id FOREIGN KEY (project_id) REFERENCES project(project_id));

CREATE TABLE subtask (
  subtask_id BIGINT AUTO_INCREMENT PRIMARY KEY,
  task_id BIGINT NOT NULL,                    -- a subtask belongs to ONE task
  subtask_name VARCHAR(255),
  unit_type VARCHAR(20),
  target_productivity INT,
  status VARCHAR(10),
  app_subtask_id BIGINT NOT NULL,             -- id in the wave database
  UNIQUE (task_id, app_subtask_id),
  CONSTRAINT fk_subtask_task_id FOREIGN KEY (task_id) REFERENCES task(task_id));

-- ---------------------------------------------------------------- who works where
CREATE TABLE manager_task (
  manager_id BIGINT NOT NULL, task_id BIGINT NOT NULL,
  PRIMARY KEY (manager_id, task_id),
  CONSTRAINT fk_manager_task_manager_id FOREIGN KEY (manager_id) REFERENCES project_manager(user_id),
  CONSTRAINT fk_manager_task_task_id FOREIGN KEY (task_id) REFERENCES task(task_id));

CREATE TABLE supervisor_subtask (
  supervisor_id BIGINT NOT NULL, subtask_id BIGINT NOT NULL,
  PRIMARY KEY (supervisor_id, subtask_id),
  CONSTRAINT fk_supervisor_subtask_supervisor_id FOREIGN KEY (supervisor_id) REFERENCES supervisor(user_id),
  CONSTRAINT fk_supervisor_subtask_subtask_id FOREIGN KEY (subtask_id) REFERENCES subtask(subtask_id));

CREATE TABLE employee_subtask (
  employee_id BIGINT NOT NULL, subtask_id BIGINT NOT NULL,
  PRIMARY KEY (employee_id, subtask_id),
  CONSTRAINT fk_employee_subtask_employee_id FOREIGN KEY (employee_id) REFERENCES employee(user_id),
  CONSTRAINT fk_employee_subtask_subtask_id FOREIGN KEY (subtask_id) REFERENCES subtask(subtask_id));

CREATE TABLE work_log (
  log_id BIGINT PRIMARY KEY,
  employee_id BIGINT NOT NULL,
  subtask_id BIGINT NOT NULL,                 -- task, project and client follow from this
  affected_subtask_id BIGINT NULL,            -- for downtime: the work that was held up
  work_date DATE NOT NULL,
  start_time TIME, end_time TIME,
  units_completed INT NOT NULL,
  notes VARCHAR(255),
  CONSTRAINT fk_work_log_employee_id FOREIGN KEY (employee_id) REFERENCES employee(user_id),
  CONSTRAINT fk_work_log_subtask_id FOREIGN KEY (subtask_id) REFERENCES subtask(subtask_id),
  CONSTRAINT fk_work_log_affected_subtask_id FOREIGN KEY (affected_subtask_id) REFERENCES subtask(subtask_id),
  INDEX (work_date));

-- ---------------------------------------------------------------- copy the data
INSERT INTO user_type VALUES (1,'SuperAdmin'), (2,'Admin'), (3,'ProjectManager'), (4,'Supervisor'),
                             (5,'Employee'), (6,'SolutionsManager');
INSERT INTO app_user
  SELECT u.id, t.user_type_id, u.username, u.full_name, u.email, u.is_active, COALESCE(u.archived, 0)
  FROM wave.user u JOIN user_type t ON t.name = u.user_type;
INSERT INTO project_manager (user_id) SELECT id FROM wave.user WHERE user_type = 'ProjectManager';
INSERT INTO supervisor (user_id) SELECT id FROM wave.user WHERE user_type = 'Supervisor';
INSERT INTO employee (user_id) SELECT id FROM wave.user WHERE user_type = 'Employee';

INSERT INTO client SELECT id, client_code, client_name, COALESCE(archived, 0) FROM wave.client;
INSERT INTO project
  SELECT id, client_id, project_code, project_name, office, service_line, sub_task_status, COALESCE(archived, 0)
  FROM wave.project;

-- A task keeps its app id on its first project. If the app shares it with more
-- projects (e.g. Down Time), each extra project gets its own copy with a new id.
INSERT INTO task (task_id, project_id, task_name, app_task_id)
  SELECT t.id, MIN(tp.project_id), t.task_name, t.id
  FROM wave.task t JOIN wave.task_project tp ON tp.task_id = t.id
  GROUP BY t.id, t.task_name;
INSERT INTO task (project_id, task_name, app_task_id)
  SELECT tp.project_id, t.task_name, t.id
  FROM wave.task_project tp JOIN wave.task t ON t.id = tp.task_id
  WHERE NOT EXISTS (SELECT 1 FROM task n WHERE n.task_id = t.id AND n.project_id = tp.project_id);

INSERT INTO subtask (subtask_id, task_id, subtask_name, unit_type, target_productivity, status, app_subtask_id)
  SELECT s.id, MIN(n.task_id), s.subtask_name, s.unit_type, s.target_productivity, s.sub_task_status, s.id
  FROM wave.subtask s
  JOIN wave.task_subtask ts ON ts.subtask_id = s.id
  JOIN task n ON n.app_task_id = ts.task_id
  GROUP BY s.id, s.subtask_name, s.unit_type, s.target_productivity, s.sub_task_status;
INSERT INTO subtask (task_id, subtask_name, unit_type, target_productivity, status, app_subtask_id)
  SELECT n.task_id, s.subtask_name, s.unit_type, s.target_productivity, s.sub_task_status, s.id
  FROM wave.subtask s
  JOIN wave.task_subtask ts ON ts.subtask_id = s.id
  JOIN task n ON n.app_task_id = ts.task_id
  WHERE NOT EXISTS (SELECT 1 FROM subtask x WHERE x.subtask_id = s.id AND x.task_id = n.task_id);

INSERT INTO manager_task
  SELECT DISTINCT m.project_manager_id, n.task_id
  FROM wave.project_manager_task m
  JOIN task n ON n.app_task_id = m.task_id
  JOIN project_manager pm ON pm.user_id = m.project_manager_id;
INSERT INTO supervisor_subtask
  SELECT DISTINCT a.supervisor_id, n.subtask_id
  FROM wave.supervisor_subtask a
  JOIN subtask n ON n.app_subtask_id = a.subtask_id
  JOIN supervisor s ON s.user_id = a.supervisor_id;
INSERT INTO employee_subtask
  SELECT DISTINCT a.employee_id, n.subtask_id
  FROM wave.subtask_employee a
  JOIN subtask n ON n.app_subtask_id = a.subtask_id
  JOIN employee e ON e.user_id = a.employee_id;

-- A log says which project it was for, so it lands on that project's copy.
INSERT INTO work_log
  SELECT p.id, p.employee_id, n.subtask_id,
         (SELECT MIN(a.subtask_id) FROM subtask a JOIN task at2 ON at2.task_id = a.task_id
           WHERE a.app_subtask_id = p.affected_subtask_id AND at2.project_id = p.project_id),
         p.date, p.start_time, p.end_time, p.units_completed, p.notes
  FROM wave.productivity p
  JOIN subtask n ON n.app_subtask_id = p.subtask_id
  JOIN task t ON t.task_id = n.task_id AND t.project_id = p.project_id
  JOIN employee e ON e.user_id = p.employee_id
  WHERE n.subtask_id = (SELECT MIN(n2.subtask_id) FROM subtask n2 JOIN task t2 ON t2.task_id = n2.task_id
                        WHERE n2.app_subtask_id = p.subtask_id AND t2.project_id = p.project_id);

-- ---------------------------------------------------------------- ready-made views
-- Pick any id or name at any level and read the rest of the chain.
CREATE VIEW v_work_tree AS
SELECT c.client_id, c.client_name, p.project_id, p.project_code, p.project_name,
       t.task_id, t.task_name, s.subtask_id, s.subtask_name, s.status
FROM client c
JOIN project p ON p.client_id = c.client_id
JOIN task t    ON t.project_id = p.project_id
JOIN subtask s ON s.task_id = t.task_id;

-- Every person and every subtask they are on.
CREATE VIEW v_people_work AS
SELECT a.role, u.user_id, u.staff_id, u.full_name, w.*
FROM (SELECT 'Project manager' role, m.manager_id user_id, s.subtask_id
        FROM manager_task m JOIN subtask s ON s.task_id = m.task_id
      UNION ALL SELECT 'Supervisor', supervisor_id, subtask_id FROM supervisor_subtask
      UNION ALL SELECT 'Employee', employee_id, subtask_id FROM employee_subtask) a
JOIN app_user u ON u.user_id = a.user_id
JOIN v_work_tree w ON w.subtask_id = a.subtask_id;

-- Project manager -> supervisor -> employee, linked through the subtask they share.
CREATE VIEW v_team AS
SELECT w.client_name, w.project_name, w.task_name, w.subtask_name, w.subtask_id,
       pm.full_name project_manager, su.full_name supervisor, em.full_name employee, em.staff_id employee_staff_id
FROM v_work_tree w
LEFT JOIN manager_task mt       ON mt.task_id = w.task_id
LEFT JOIN app_user pm           ON pm.user_id = mt.manager_id
LEFT JOIN supervisor_subtask ss ON ss.subtask_id = w.subtask_id
LEFT JOIN app_user su           ON su.user_id = ss.supervisor_id
LEFT JOIN employee_subtask es   ON es.subtask_id = w.subtask_id
LEFT JOIN app_user em           ON em.user_id = es.employee_id;

CREATE VIEW v_work_log AS
SELECT l.log_id, l.work_date, l.start_time, l.end_time, l.units_completed,
       u.staff_id, u.full_name, w.client_name, w.project_name, w.task_name, w.subtask_name
FROM work_log l
JOIN app_user u ON u.user_id = l.employee_id
JOIN v_work_tree w ON w.subtask_id = l.subtask_id;

-- ---------------------------------------------------------------- problems found in the app's data
CREATE VIEW v_problems AS
          SELECT 'Task with no project (left out)' problem, t.id app_id, t.task_name detail
          FROM wave.task t WHERE NOT EXISTS (SELECT 1 FROM wave.task_project x WHERE x.task_id = t.id)
UNION ALL SELECT 'Task shared by several projects', t.id, CONCAT(t.task_name, ' (', COUNT(*), ' projects)')
          FROM wave.task t JOIN wave.task_project x ON x.task_id = t.id GROUP BY t.id, t.task_name HAVING COUNT(*) > 1
UNION ALL SELECT 'Subtask with no task (left out)', s.id, s.subtask_name
          FROM wave.subtask s WHERE NOT EXISTS (SELECT 1 FROM wave.task_subtask x WHERE x.subtask_id = s.id)
UNION ALL SELECT 'Subtask shared by several tasks', s.id, CONCAT(s.subtask_name, ' (', COUNT(*), ' tasks)')
          FROM wave.subtask s JOIN wave.task_subtask x ON x.subtask_id = s.id GROUP BY s.id, s.subtask_name HAVING COUNT(*) > 1
UNION ALL SELECT 'Task with no project manager', task_id, task_name
          FROM task t WHERE NOT EXISTS (SELECT 1 FROM manager_task x WHERE x.task_id = t.task_id)
UNION ALL SELECT 'Subtask with no supervisor', subtask_id, subtask_name
          FROM subtask s WHERE NOT EXISTS (SELECT 1 FROM supervisor_subtask x WHERE x.subtask_id = s.subtask_id)
UNION ALL SELECT 'Supervisor with no subtask', u.user_id, CONCAT(u.staff_id, ' ', u.full_name)
          FROM supervisor s JOIN app_user u ON u.user_id = s.user_id
          WHERE NOT EXISTS (SELECT 1 FROM supervisor_subtask x WHERE x.supervisor_id = s.user_id)
UNION ALL SELECT 'Employee with no subtask', u.user_id, CONCAT(u.staff_id, ' ', u.full_name)
          FROM employee e JOIN app_user u ON u.user_id = e.user_id
          WHERE NOT EXISTS (SELECT 1 FROM employee_subtask x WHERE x.employee_id = e.user_id)
UNION ALL SELECT 'Work log whose project does not match its subtask (left out)', p.id, CONCAT('log date ', p.date)
          FROM wave.productivity p WHERE NOT EXISTS (SELECT 1 FROM work_log l WHERE l.log_id = p.id);

-- ---------------------------------------------------------------- users and relationships at a glance
-- One row per user. Admins and super admins have no assignments: they manage everything.
CREATE VIEW v_users AS
SELECT u.user_id, u.staff_id, u.full_name, ut.name user_type,
       COUNT(DISTINCT w.client_id)  clients,
       COUNT(DISTINCT w.project_id) projects,
       COUNT(DISTINCT w.task_id)    tasks,
       COUNT(DISTINCT w.subtask_id) subtasks
FROM app_user u
JOIN user_type ut ON ut.user_type_id = u.user_type_id
LEFT JOIN v_people_work w ON w.user_id = u.user_id
GROUP BY u.user_id, u.staff_id, u.full_name, ut.name;

-- Every foreign key: which column points at which.
CREATE VIEW v_relationships AS
SELECT table_name AS from_table, column_name AS from_column,
       referenced_table_name AS to_table, referenced_column_name AS to_column
FROM information_schema.key_column_usage
WHERE table_schema = 'wave2' AND referenced_table_name IS NOT NULL;

-- ---------------------------------------------------------------- examples (run these by hand)
-- Client of a subtask:   SELECT client_name, project_name, task_name FROM v_work_tree WHERE subtask_id = 1;
-- Client of a task:      SELECT DISTINCT client_name, project_name FROM v_work_tree WHERE task_id = 1;
-- Everything of a client:SELECT * FROM v_work_tree WHERE client_name = 'Scandit';
-- A person's work:       SELECT * FROM v_people_work WHERE staff_id = '3034';
-- A supervisor's people: SELECT DISTINCT employee, client_name, subtask_name FROM v_team WHERE supervisor = 'Name';
-- What is wrong:         SELECT * FROM v_problems;
