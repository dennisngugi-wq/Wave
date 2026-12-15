# WAVE — Workforce Attendance & Value Evaluation

WAVE is a Spring Boot / Hibernate / Thymeleaf employee management platform used internally at
Digital Divide Data (DDD). It tracks clients, projects, tasks, subtasks, employees,
supervisors, project managers, solutions managers, and productivity logs, with role-based
dashboards, batch Excel uploads, report generation, and an audit log.

## Features

- **Client / Project / Task / Subtask hierarchy** — create, edit, archive, search, and
  cascade-delete clients and their projects/tasks/subtasks.
- **Role-based panels** — Super Admin, Admin, Solutions Manager, Project Manager,
  Supervisor, Employee, each with their own dashboard and permissions.
- **Productivity tracking** — employees log daily productivity (start/end time, break time,
  units completed); low productivity requires a reason.
- **Target management** — Solutions Managers set per-subtask targets or managed target
  levels (VERY_HIGH/HIGH/MEDIUM/LOW/VERY_LOW).
- **Batch uploads** — bulk-create projects and employees from `.xlsx`/`.xls` files.
- **Project cloning** — duplicate an existing project's task/subtask structure under a new
  name and code.
- **Reports** — async job-based Excel report generation (full and summary) for subtasks,
  downloadable once complete.
- **Project documents** — upload, view, download, and delete files attached to a project.
- **Audit log** — every create/update/delete/archive action is recorded and searchable by
  username, action, or entity type.

## Tech Stack

- Java, Spring Boot (Spring MVC, Spring Data JPA, Spring Security)
- Hibernate / JPA (MySQL dialect)
- Thymeleaf (server-rendered views)
- MySQL 8
- Apache POI (Excel read/write for batch upload and reports)
- BCrypt password hashing

## Prerequisites

- JDK 17 or later (check `<java.version>` in `pom.xml` and adjust if different)
- Maven (or use the bundled `./mvnw` / `mvnw.cmd`)
- MySQL 8 running locally (or reachable) with a database named `wave`

## 1. Set up the database

```bash
mysql -u root -p
```

```sql
CREATE DATABASE wave;
```

Hibernate will create/update the tables automatically on startup because
`spring.jpa.hibernate.ddl-auto=update` is set in `application.properties`.

## 2. Configure `application.properties`

The file lives at `src/main/resources/application.properties`. Update these values for your
environment before running:

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/wave?allowPublicKeyRetrieval=true&useSSL=false
spring.datasource.username=root
spring.datasource.password=YOUR_DB_PASSWORD
```

Other settings you may want to review/change:

| Property | Purpose |
|---|---|
| `app.users.start.password` | Default password assigned to newly created users |
| `app.superadmin.*` | Seed super admin account details |
| `default.project.manager.*` | Auto-created default PM used on every new project |
| `default.supervisor.*` | Auto-created default supervisor used on every new project |
| `default.task.names` | Names of the two default tasks (Company Downtime, Project Downtime) |
| `default.company.downtime.subtasks` | Subtasks under Company Downtime |
| `default.project.downtime.subtasks` | Subtasks under Project Downtime |
| `app.project-documents.storage-path` | Filesystem folder where uploaded project documents are stored |

**Important:** `app.project-documents.storage-path` currently points to
`/home/ubuntu/wave-project-documents`. On your machine, change it to a real folder that
exists and is writable, e.g.:

```properties
app.project-documents.storage-path=/home/YOUR_USERNAME/wave-project-documents
```

Create that folder first:

```bash
mkdir -p /home/YOUR_USERNAME/wave-project-documents
```

Don't commit real database passwords to source control — consider moving secrets to
environment variables or a `.env`/`application-local.properties` that's git-ignored.

## 3. Build and run

From the project root (where `pom.xml` is):

```bash
# Build (skips tests for a faster first run, optional)
./mvnw clean package -DskipTests

# Run
./mvnw spring-boot:run
```

Or, if you prefer running the packaged jar:

```bash
./mvnw clean package
java -jar target/wave-0.0.1-SNAPSHOT.jar
```

(Adjust the jar filename to match what's actually produced in `target/` — check
`<artifactId>` and `<version>` in `pom.xml`.)

By default the app starts on **http://localhost:8080**.

## 4. First login

On first startup, the seed super admin account is created from these properties:
