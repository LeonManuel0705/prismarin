# PRISMARIN Infrastructure

Docker Compose stack for a test network or local development: MongoDB and MariaDB as shared storage, Redis as the cross server message bus, plus Prometheus and Grafana for monitoring.

## Starting

```
cd infra
cp .env.example .env
docker compose up -d
```

The `.env` copy is optional: every variable has a default in `docker-compose.yml`, so `docker compose up -d` works out of the box. Change the passwords in `.env` for anything that is not a throwaway local setup.

Check the stack:

```
docker compose ps
docker compose logs -f mongodb redis mariadb
```

All ports are bound to `127.0.0.1` only, so nothing is reachable from the outside:

| Service | Address |
| --- | --- |
| MongoDB | `127.0.0.1:27017` |
| Redis | `127.0.0.1:6379` |
| MariaDB | `127.0.0.1:3306` |
| Prometheus | `127.0.0.1:9090` |
| Grafana | `127.0.0.1:3000` |
| redis-exporter | `127.0.0.1:9121` |
| mongodb-exporter | `127.0.0.1:9216` |

Grafana login: `admin` / `prismarin` (override with `GRAFANA_ADMIN_USER` and `GRAFANA_ADMIN_PASSWORD`). Anonymous access is disabled. The Prometheus datasource and the "PRISMARIN Infra" dashboard are provisioned automatically from `grafana/provisioning`.

## Connecting the Minecraft servers

PrismarinCore and PrismarinVelocity write a default `config.yml` on the first start. To move a server from local files onto this stack, set either MongoDB:

```yaml
server-id: lobby-1
storage:
  mode: MONGO
  mongo:
    uri: mongodb://localhost:27017
    database: prismarin
redis:
  enabled: true
  host: localhost
  port: 6379
  password: ""
```

or MariaDB, with the database and user from `.env`:

```yaml
storage:
  mode: MARIADB
  mysql:
    host: localhost
    port: 3306
    database: prismarin
    username: prismarin
    password: prismarin
    properties:
      sslMode: disable
```

`storage.mode` moves profiles, balances and all other documents from local JSON files into the shared database. `redis.enabled: true` switches the message bus from in process to Redis pub/sub, which live updates between servers need. Give every server a unique `server-id`, and use `/prismarin migrate` to move existing data from one storage to another.

## Monitoring

Prometheus scrapes itself, the redis-exporter and the mongodb-exporter every 15 seconds (`prometheus/prometheus.yml`). The provisioned dashboard shows Redis ops/sec and memory, MongoDB connections and opcounters, and the up status of all scrape targets.
