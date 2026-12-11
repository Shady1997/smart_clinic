# Monitoring with Prometheus, Grafana and OpenSearch (all open source)

Prometheus, Grafana and OpenSearch run on the same machine as the app, outside Docker.

```
 API ──metrics :9081 (this machine only)──▶ Prometheus :9090 ──▶ Grafana :3000→(see note) dashboards + alerts
 API/web ──logs──▶ Fluent Bit (container) ──▶ OpenSearch :9200 ──▶ Grafana (OpenSearch data source) / OpenSearch Dashboards
```

| File | What it is |
|---|---|
| `docker-compose.monitoring.yml` | Opens metrics on 127.0.0.1:9081, JSON logs, Fluent Bit. Used when `MONITORING_ENABLED=true` in `.env`. |
| `prometheus/smart-clinic-scrape.yml` | Scrape job to paste into `/etc/prometheus/prometheus.yml`. |
| `prometheus/smart-clinic-alerts.yml` | Alerts: API down, 5xx errors, slow requests, memory. |
| `grafana/smart-clinic-dashboard.json` | Dashboard: health, traffic, errors, response times, endpoints, JVM, MongoDB, log levels. |
| `fluent-bit/*.conf` | Log shipping to OpenSearch, index `smart-clinic-YYYY.MM.DD`. |

`.env` settings: `MONITORING_ENABLED`, `METRICS_PORT` (9081), `OPENSEARCH_HOST` (host.docker.internal),
`OPENSEARCH_PORT` (9200), `OPENSEARCH_TLS` (On/Off), `OPENSEARCH_USER`, `OPENSEARCH_PASSWORD`.

Nothing here is reachable from the internet: metrics and Fluent Bit listen on 127.0.0.1 only, and ngrok forwards
only the website. Keep Grafana, Prometheus and OpenSearch on localhost too (or behind a password), because logs
may contain email addresses and request paths.

Note: the app's local (non-tunnel) mode also uses port 3000 for the website, the same default as Grafana.
In tunnel mode the website has no host port, so Grafana can keep 3000.
