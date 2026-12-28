#!/usr/bin/env bash
# First-time setup of WAVE on an empty Ubuntu server.
#   sudo bash setup-server.sh [database-dump.sql]
# Put wave-0.0.1-SNAPSHOT.jar in the same folder. Safe to run again: it keeps existing settings and data.
set -euo pipefail

[ "$(id -u)" -eq 0 ] || { echo "Run with sudo."; exit 1; }
command -v apt-get >/dev/null || { echo "This script expects Ubuntu."; exit 1; }
HERE=$(cd "$(dirname "$0")" && pwd)
JAR="$HERE/wave-0.0.1-SNAPSHOT.jar"
DUMP="${1:-}"
[ -f "$JAR" ] || { echo "Missing $JAR"; exit 1; }
[ -z "$DUMP" ] || [ -f "$DUMP" ] || { echo "Missing $DUMP"; exit 1; }

export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q openjdk-17-jre-headless mysql-server openssl curl

id wave >/dev/null 2>&1 || useradd --system --home /opt/wave --shell /usr/sbin/nologin wave
install -d -o wave -g wave -m 750 /opt/wave /opt/wave/documents /opt/wave/logs
install -o wave -g wave -m 640 "$JAR" /opt/wave/wave.jar

systemctl enable --now mysql
PROPS=/opt/wave/application.properties
if [ ! -f "$PROPS" ]; then
	DB_PASS=$(openssl rand -hex 24)
	mysql <<SQL
CREATE DATABASE IF NOT EXISTS wave CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'wave'@'localhost';
ALTER USER 'wave'@'localhost' IDENTIFIED BY '$DB_PASS';
GRANT ALL PRIVILEGES ON wave.* TO 'wave'@'localhost';
SQL
	umask 077
	cat >"$PROPS" <<EOF
server.port=8080
server.servlet.session.timeout=30m

spring.datasource.url=jdbc:mysql://127.0.0.1:3306/wave?allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=UTC
spring.datasource.username=wave
spring.datasource.password=$DB_PASS
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false
spring.jpa.open-in-view=false
spring.jpa.properties.hibernate.default_batch_fetch_size=200

spring.servlet.multipart.max-file-size=25MB
spring.servlet.multipart.max-request-size=25MB
app.project-documents.storage-path=/opt/wave/documents

app.superadmin.username=superadmin
app.superadmin.fullname=WAVE Super Admin
app.superadmin.email=superadmin@digitaldividedata.com
app.superadmin.password=$(openssl rand -base64 15)
app.users.start.password=$(openssl rand -base64 12)
default.project.manager.fullname=Default Project Manager
default.project.manager.username=DddDefaultProjectManager
default.project.manager.email=default.pm@digitaldividedata.com
default.project.manager.startpassword=$(openssl rand -base64 15)
default.supervisor.fullname=Default Supervisor
default.supervisor.username=DddDefaultSupervisor
default.supervisor.email=default.supervisor@digitaldividedata.com
default.supervisor.startpassword=$(openssl rand -base64 15)
default.task.name=Project Down Time
wave.default.taskNames=Project Down Time
wave.default.subtaskNames=Meeting,Client Technical Downtime,3rd Party Tool Technical Downtime,DDD Technical Downtime,Idle Time (No work),Practice work,Break Time
app.remember-me.key=$(openssl rand -hex 32)

logging.file.name=/opt/wave/logs/wave.log
logging.level.root=INFO
logging.logback.rollingpolicy.max-file-size=10MB
logging.logback.rollingpolicy.max-history=30
logging.logback.rollingpolicy.total-size-cap=500MB

# Email stays off until it is set up in Settings > Email.
wave.mail.enabled=false
wave.base-url=http://CHANGE_ME:8080
wave.mail.monthly.cron=0 0 7 1 * *
EOF
	chown wave:wave "$PROPS"
	umask 022
fi

# Import a dump only into an empty database, so a second run never overwrites data.
if [ -n "$DUMP" ]; then
	TABLES=$(mysql -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='wave'")
	if [ "$TABLES" -eq 0 ]; then mysql wave <"$DUMP"; else echo "Database already has tables; dump not imported."; fi
fi

cat >/etc/systemd/system/wave.service <<EOF
[Unit]
Description=WAVE
After=network.target mysql.service
Requires=mysql.service

[Service]
User=wave
WorkingDirectory=/opt/wave
ExecStart=/usr/bin/java -jar /opt/wave/wave.jar
Restart=on-failure
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable wave
systemctl restart wave

for _ in $(seq 1 60); do
	curl -fs -o /dev/null http://127.0.0.1:8080/ && { echo "WAVE is running."; exit 0; }
	sleep 3
done
echo "WAVE did not answer. See: journalctl -u wave -n 80"
exit 1
