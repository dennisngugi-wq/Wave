# WAVE – User Acceptance Test report

Date: 2026-12-14 · Build tested: working tree (`main`, uncommitted changes) · Method: scripted end-to-end HTTP tests per role
(superadmin, admin, project manager, supervisor ×2, solutions manager, employee ×2) on a clean scratch database and on a
copy of the live export (2,176 users, 63 projects, 500 subtasks), plus a browser pass (Chrome). The running 8081 app and the
local `wave` database were not touched. Scripts: `docs/uat/` (`regress.py` re-runs every fix check on a fresh DB).

Legend: **FIXED** = changed in code and re-tested · **OPEN** = needs a decision/work · **INFO** = note.

## 1. Defects (ranked)

| # | Sev | Area | Issue | Status / what to adjust |
|---|-----|------|-------|-------------------------|
| 1 | Blocker | Projects | `AdminController.addProject` looked up the default PM by hard-coded `"DddDefaultPm"` while config/batch upload use `default.project.manager.username`. Any env where they differ: the 2nd project (and every batch upload) fails with a duplicate-email error. Shipped `deploy/application.properties.server.example` has `DddDefaultProjectManager` / `default.pm@…`, live DB has `DddDefaultPm` / `ddd.default.pm@ddd.com`. | **FIXED** (lookups use the config values). **OPEN:** before deploying set live config to `DddDefaultPm`, `ddd.default.pm@ddd.com`, supervisor `ddd.default.supervisor@ddd.com`, and `default.task.name` to the live task name (`Project Downtime`), otherwise duplicate default accounts/downtime tasks are created on live. |
| 2 | Critical | Data loss | Deleting a project (or client) deleted the shared downtime task, its subtasks and **all their time logs** for every project (guard only matched the exact configured name; live names are "Company/Project Downtime", so on live the guard refused every delete instead). | **FIXED** (shared downtime tasks are only unlinked; guard recognises live names). |
| 3 | High | Access control | Supervisors could view/edit/delete **any** employee's logs, view any team, deactivate any employee, edit any employee record, add people to other projects' subtasks, request reports on any subtask. | **FIXED** in `SupervisorController` (same rule as `/people/{id}`: admins/managers all, supervisors only subtasks they oversee). |
| 4 | High | Access control | Report downloads/status used sequential job IDs with no ownership check; status also leaked the server file path. | **FIXED** (scope check, path removed). |
| 5 | High | Security | Destructive/state-changing actions are plain **GET** links (`delete-client/project/task/subtask`, `archive-*`, `toggle-*`, `delete-productivity-log`, `delete-all-subtask-logs`) so CSRF protection does not apply and a link/prefetch can delete data. | **OPEN** – convert to POST forms with the CSRF token (≈20 templates). Highest remaining risk. |
| 6 | High | Security | New accounts' first password = username/Staff ID, and `/first-login/keep` lets users keep it. `app.users.start.password` is unused. No lockout/rate limit (25 wrong logins then success). Min password length 4. | **OPEN** – remove "keep", enforce ≥8 chars, add throttling/lockout. |
| 7 | High | Deploy | Live is plain HTTP on `:8080` (per notes): passwords travel in clear. Session cookie has no `Secure`/`SameSite`; no CSP / Referrer-Policy; `;jsessionid=` appears in redirects. | **OPEN** – HTTPS reverse proxy; `server.servlet.session.cookie.secure=true`, `same-site=lax`, `tracking-modes=cookie`. |
| 8 | High | PM | "View employees" on every subtask for a PM dropped the connection (shared template missing its model). | **FIXED** (redirects to the team page like admin). |
| 9 | Medium | Productivity | Server accepted a log for an **archived/closed** project (only the dropdown hid it). | **FIXED**. |
| 10 | Medium | Front end | `wave-live.js` threw `TypeError` on every page for every user: live bell/badge/cross-tab updates never started. | **FIXED** (`static/js/wave-live.js`). Needs a rebuild/redeploy to take effect. |
| 11 | Medium | Solutions manager | `/employee/fill-productivity` (and POST/logs/continue) crashed with NPE for non-employee accounts allowed by the security config. | **FIXED** (redirect to profile). |
| 12 | Medium | Errors | Every handled error and unknown ID returns **HTTP 200** with the error page; missing/invalid IDs are logged as ERROR stack traces; `edit-productivity-log` 404 is logged as "unhandled". | **OPEN** – set 404/400/500 status in `GlobalExceptionHandler`, handle `NoSuchElement/IllegalArgument/MissingServletRequestParameter` quietly. |
| 13 | Medium | Validation | Accepted: negative subtask target (SM page and batch upload), inverted target levels (Very High < Very Low), whitespace-only client name, usernames like `a b<c>`, blank task/subtask rows in batch upload, project/subtask name starting with `=` (spreadsheet formula injection in exports), >255-char name and case-variant duplicate Staff ID (`UPPER9`/`upper9`) → generic error page, `add-task` with a non-existent project creates an orphan task silently, duplicate project code in batch upload gives no message. | **OPEN** – add server-side validation. |
| 14 | Low | Docs/features | README promises **project cloning**, **project documents** and an **audit log**; none has a route/UI (`ProjectCloneService` unused, `app.project-documents.storage-path` unused). | **OPEN** – implement or remove from README. |
| 15 | Low | Config | `app.superadmin.username` ignored (login is the e-mail). Approvals route to Super Admin unless office "location admins" are set (`/admin/location-admins`). Leave needs the "Leave Days" subtask (present on live; fresh installs must run the downtime seeder). Batch project upload ignores `.XLSX` upper-case extension and files saved by openpyxl/pandas (header read via `setCellType`; Excel/LibreOffice files work). | **OPEN/INFO**. |
| 16 | Info | Policy | PM and Admin see all projects/people by design (`seesEveryone`). | Confirm this is intended. |
| 17 | Info | Build | Default JDK 25 here fails (`release 17 not supported`); build with JDK 17. The only test is a context-load test (no real automated coverage; surefire offline not available). | Add tests from `docs/uat/regress.py` as CI. |

## 2. What passed

Login/logout, CSRF on all POSTs, forced first-login password change, role panels and menus; client/PM/supervisor/SM/admin/project/task/subtask creation; approvals (approve, decline, employee visibility); employee productivity (valid entry, auto break entry, 25 negative cases: overlap, bad times, units, future/old dates, late reason, break rules, bad IDs, XSS payload escaped); PM/admin summary and full reports and supervisor report generate + download as valid xlsx; employee batch upload (duplicates, bad e-mail, missing fields, existing IDs); batch project upload (bad office/unit/client, target>upper, text/decimal numbers); messaging rules and output escaping; password reset is correctly restricted; delete cascades leave no orphan rows; 116 admin pages on live-sized data all < 0.8 s with no server errors; no actuator/h2/swagger/.git exposure; XSS escaped on lists.

## 3. Before go-live (order)

1. Rebuild with JDK 17, deploy the fixed code; fix live config values (item 1) **before** first start.
2. Convert GET destructive links to POST (5), fix password policy (6), enable HTTPS and cookie flags (7).
3. Status codes + validation (12, 13); decide README items (14).
4. Re-run `docs/uat/regress.py` (needs a fresh scratch DB) after each change.

Files changed: `AdminController`, `SupervisorController`, `ProjectManagerController`, `EmployeeController`, `static/js/wave-live.js`. Nothing was committed.
