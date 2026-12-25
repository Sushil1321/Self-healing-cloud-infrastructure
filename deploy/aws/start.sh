#!/usr/bin/env bash
set -euo pipefail

ENV_FILE="/etc/self-healing-infrastructure.env"
if [[ ! -r "$ENV_FILE" ]]; then
    echo "Missing $ENV_FILE. Create it with the AWS bootstrap values first." >&2
    exit 1
fi

set -a
source "$ENV_FILE"
set +a

docker network inspect self-healing >/dev/null 2>&1 || docker network create self-healing
docker volume inspect self-healing-mysql-data >/dev/null 2>&1 || docker volume create self-healing-mysql-data

if ! docker container inspect self-healing-mysql >/dev/null 2>&1; then
    docker run -d \
        --name self-healing-mysql \
        --restart unless-stopped \
        --network self-healing \
        -e MYSQL_ROOT_PASSWORD="$MYSQL_ROOT_PASSWORD" \
        -e MYSQL_DATABASE=self_healing_db \
        -e MYSQL_USER=selfhealing \
        -e MYSQL_PASSWORD="$MYSQL_PASSWORD" \
        -v self-healing-mysql-data:/var/lib/mysql \
        mysql:8.4 \
        --innodb-buffer-pool-size=96M \
        --performance-schema=OFF
fi

ready=false
for attempt in $(seq 1 30); do
    if docker exec self-healing-mysql sh -c 'mysqladmin ping -h 127.0.0.1 -uroot -p"$MYSQL_ROOT_PASSWORD" --silent' >/dev/null 2>&1; then
        ready=true
        break
    fi
    sleep 2
done
if [[ "$ready" != "true" ]]; then
    docker logs --tail 100 self-healing-mysql
    echo "MySQL did not become ready." >&2
    exit 1
fi

docker pull "$BACKEND_IMAGE"
docker rm -f self-healing-backend >/dev/null 2>&1 || true
docker run -d \
    --name self-healing-backend \
    --restart unless-stopped \
    --network self-healing \
    --add-host host.docker.internal:host-gateway \
    -p 8080:8080 \
    -e SPRING_DATASOURCE_URL=jdbc:mysql://self-healing-mysql:3306/self_healing_db \
    -e SPRING_DATASOURCE_USERNAME=selfhealing \
    -e SPRING_DATASOURCE_PASSWORD="$MYSQL_PASSWORD" \
    -e JWT_SECRET="$JWT_SECRET" \
    -e APP_DEPLOY_ALLOWED_EMAILS="$APP_DEPLOY_ALLOWED_EMAILS" \
    -e APP_DEPLOY_PUBLIC_BASE_URL="$APP_DEPLOY_PUBLIC_BASE_URL" \
    -e APP_DEPLOY_HEALTH_HOST=host.docker.internal \
    -e APP_MONITOR_LEGACY_ENABLED=false \
    -v /var/run/docker.sock:/var/run/docker.sock \
    "$BACKEND_IMAGE"

echo "Backend started. Check its startup with: docker logs -f self-healing-backend"
