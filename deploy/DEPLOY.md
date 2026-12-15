# Deploying WAVE (EC2 `wave`)

1. **Back up** on the server: `mysqldump -u root -p wave > wave-backup-$(date +%F).sql`, and copy the old jar. Check the dump ends with "Dump completed".
2. **Upload** `deploy/wave-0.0.1-SNAPSHOT.jar` to `/home/ubuntu/` (built with `./mvnw -Pprod -DskipTests package`; it contains no passwords or laptop paths).
3. **Settings file**: copy `deploy/application.properties.server.example` to `/home/ubuntu/application.properties`, replace every `CHANGE_ME`, then `chmod 600` it. Spring Boot reads it from next to the jar.
4. **Restart**: `pkill -f wave-0.0.1-SNAPSHOT.jar; cd /home/ubuntu && nohup java -jar wave-0.0.1-SNAPSHOT.jar > myapp.log 2>&1 &` then `tail -f myapp.log` until "Started WaveApplication".
5. **Check**: sign in, open Dashboard, Messages, My Requests; then Settings > Email to decide whether email stays off.

Roll back: stop the app, start the old jar, restore the SQL dump only if data was damaged (new columns are additions and do no harm to the old jar).
