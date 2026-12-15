# WAVE database

UML class diagram of the local database, with the relationships in `db-relationships.sql` applied.

- Solid line: enforced by a foreign key. Dotted line: the ID is stored, but nothing enforces it.
- `<<new>>`: table added compared with the original code.
- Many-to-many links are labelled with their join table.
- New columns: `user.archived`, `user.must_change_password`, `project.description`, `productivity.breaks`, `entry_mode`, `typing_practice_minutes`, `night_shift`.
- Standalone lists with no relationships: `target_level`, `task_name_option`, `subtask_name_option`, `work_catalogue`.
- `Employee`, `Supervisor` and the other user types share the one `user` table.

```mermaid
classDiagram
direction LR
class Client {
  bigint id PK
  bit archived
  varchar client_code UQ
  varchar client_name
}
class LeavePeriod {
<<new>>
  bigint id PK
  date from_date
  varchar leave_type
  varchar returned_by
  date returned_on
  bigint subtask_id FK
  date to_date
  bigint employee_id FK
}
class LiveSession {
<<new>>
  bigint employee_id PK FK
  bigint break_since
  bigint last_seen
  bigint project_id FK
  bigint started_at
  bigint subtask_id FK
  varchar breaks
  bigint task_id FK
  bit lunch
}
class Productivity {
  bigint id PK
  bigint affected_subtask_id
  bigint affected_task_id
  date date
  decimal duration
  time end_time
  varchar notes
  bigint project_id
  time start_time
  int units_completed
  bigint employee_id FK
  bigint subtask_id FK
  varchar breaks
  varchar entry_mode
  int typing_practice_minutes
  bit night_shift
}
class Project {
  bigint id PK
  bit archived
  enum office
  varchar project_code UQ
  varchar project_name
  enum service_line
  enum sub_task_status
  bigint client_id FK
  varchar description
}
class ReportJobs {
  bigint id PK
  datetime completed_at
  datetime created_at
  date end_date
  varchar error_message
  varchar file_path
  date start_date
  varchar status
  bigint subtask_id FK
}
class Role {
  bigint id PK
  varchar name
}
class Subtask {
  bigint id PK
  bit is_targets_managed
  enum sub_task_status
  varchar subtask_name
  varchar target_level
  int target_productivity
  enum unit_type
  int upper_bound_productivity
}
class SubtaskNameOption {
  bigint id PK
  varchar name UQ
}
class TargetLevel {
  bigint id PK
  varchar level_name UQ
  int target
}
class Task {
  bigint id PK
  varchar task_name
}
class TaskNameOption {
  bigint id PK
  varchar name UQ
}
class User {
  varchar user_type
  bigint id PK
  varchar email UQ
  varchar full_name
  bit is_active
  varchar password
  varchar username UQ
  bit archived
  bit must_change_password
}
class UserRestriction {
<<new>>
  bigint id PK
  varchar code
  bigint user_id FK
}
class WorkCatalogue {
<<new>>
  bigint id PK
  varchar applicable_role
  varchar billing_status
  varchar classification
  varchar decision
  varchar guidance
  varchar proposed_subtask_name
  varchar proposed_task_name
  varchar source
  varchar subtask_name
  varchar task_name
  varchar work_state
}
User <|-- Employee
User <|-- Supervisor
User <|-- ProjectManager
User <|-- SolutionsManager
User <|-- Admin
User <|-- SuperAdmin
Client "1" --> "*" Project : client_id
Project "*" -- "*" Task : task_project
Task "*" -- "*" Subtask : task_subtask
Subtask "*" -- "*" Employee : subtask_employee
Supervisor "*" -- "*" Subtask : supervisor_subtask
ProjectManager "*" -- "*" Task : project_manager_task
User "*" -- "*" Role : user_roles
Employee "1" --> "*" Productivity : employee_id
Subtask "1" --> "*" Productivity : subtask_id
Employee "1" --> "*" LeavePeriod : employee_id
Subtask "1" --> "*" LeavePeriod : subtask_id
Employee "1" --> "0..1" LiveSession : employee_id
Project "1" --> "*" LiveSession : project_id
Task "1" --> "*" LiveSession : task_id
Subtask "1" --> "*" LiveSession : subtask_id
User "1" --> "*" UserRestriction : user_id
Subtask "1" --> "*" ReportJobs : subtask_id
Project "1" ..> "*" Productivity : project_id (not enforced)
Task "1" ..> "*" Productivity : affected_task_id (not enforced)
Subtask "1" ..> "*" Productivity : affected_subtask_id (not enforced)
```
