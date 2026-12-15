#!/bin/bash
P=$(grep '^spring.datasource.password=' /home/dennis-ngugi/Downloads/wave/src/main/resources/application.properties | cut -d= -f2-)
DB=${DB:-wave_uat}
docker exec -e MYSQL_PWD="$P" wave-mysql mysql -uroot -N -B "$DB" -e "$1" 2>&1 | grep -v 'Using a password'
