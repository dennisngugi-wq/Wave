# Adding a module to WAVE

WAVE is one Spring Boot app with clear seams, so a new module (SMS alerts, single sign-on, payroll export,
a new report…) plugs in without touching the existing ones. Follow these six steps.

## 1. Settings: in the app, never in code
- Read settings through `SettingsService` with a key prefix for your module: `settings.get("sms.sender", "WAVE")`,
  `settings.flag("sms.enabled", false)`, `settings.number("sms.port", 443)`.
- Store API keys and passwords with `settings.setSecret("sms.api-key", value, user)` and read them with
  `settings.secret("sms.api-key")`. Secrets are encrypted (AES-GCM) in the `app_setting` table and never sent to a page.
- Add a tab to the Settings page (`templates/settings-email.html` shows the pattern, `SettingsController` the
  save / test endpoints). Give every setting a working default, so only the account details need typing in.
- Add a **Send a test** / **Check connection** button, like the email test, so admins can confirm it works.
- The encryption key comes from the `WAVE_SECRET_KEY` environment variable, or `~/.wave/secret.key` (created on
  first use). Keep that file, or set the variable, when moving servers.

## 2. Who may use it
- Route security: one line in `config/SecurityConfig.java` (`/sms/**` → roles).
- Fine-grained switches per person: one entry in `config/Permission.java`. It then appears on Users & Roles, where
  a super admin can turn it off for someone.

## 3. What each person may see
- Never query "all" data in a page. Use `ReportScope.layoutFor(auth)`: it already knows that super admins and
  managers see everything, an office admin sees their office, an office supervisor their office, and a project
  supervisor their own subtasks.

## 4. Data
- New tables are JPA entities in `entity/` with a repository in `repo/`; Hibernate creates the table on start.
- Link to existing data by id (employee, subtask, project). Do not change existing tables for a module.
- Work entries: `productivity.duration` is nanoseconds (`/ 60e9` = minutes); unit type `HOURS` has no units/hour target.

## 5. Pages
- Copy the shell of an existing page (topbar, sidebar, `wave-main`) and add a menu item in
  `templates/fragments/sidebar.html` under the right role.
- Home-page figures for a team come from `TeamDashboard` and the `fragments/team-dash` fragment; reuse them.
- Excel downloads go through `ReportDownloads.stream`; new workbooks call `ReportDownloads.applyLook(wb)` for the
  WAVE header, filters and frozen top row.
- Email goes through `MailService` (it follows the Settings page; it logs instead of sending while email is off).

## 6. Before release
- Run the app on a copy of the database and click through every menu item for each role.
- Look for `ERROR` in the log. List pages must accept any `?page=` / `?size=` (the `PageParamFilter` cleans them).
