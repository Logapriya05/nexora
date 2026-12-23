# Put NEXORA online for free

The application runs on [Render](https://render.com/docs/free), the database on [Neon](https://neon.com/docs/introduction/free-plan).
Checked on 2026-12-22; free plans change, so read their pages again.

## What to expect

- After 15 minutes without a visitor the site sleeps. The next visit waits one to three minutes, because the free plan has a tenth of
  a processor. Open the site a few minutes before you show it to somebody.
- Everyone is logged out when it sleeps. Lists, alerts and prices stay in the database.
- Do not keep it awake with a monitoring service: Neon's free plan covers about 400 hours a month at its smallest size, less than a whole month.
- [daily-prices.yml](../.github/workflows/daily-prices.yml) opens the site at about 06:05 in India, so the new prices are there before the first
  visitor. GitHub pauses such schedules after 60 days without a commit; missed days are filled in at the next visit.
- There are no automatic backups. The mandi prices cannot be fetched again later, so copy the database now and then: [backup.md](backup.md).

### What runs there, and what does not

| Part | Live site | How to see it |
|---|---|---|
| Application, React pages, PostgreSQL | yes | the site itself |
| Real mandi prices | yes, every evening | page "Mandi prices" |
| Simulated catalog and demo without signing up | yes (`NEXORA_SHOWCASE=true`) | "Try the demo" |
| Redis cache | no | `docker compose --profile extras up -d` and `NEXORA_REDIS_URL` |
| Kafka for import jobs | no, the job table is used | the same with `NEXORA_KAFKA_SERVERS` |
| Prometheus and Grafana | no | `docker compose --profile monitoring up -d` and `NEXORA_METRICS_TOKEN` |

The optional parts are tested in every CI run with real Redis and Kafka containers, and tried by hand with Grafana. They need more memory than the free plan has.

## 1. Database

1. Create an account and a project on Neon. PostgreSQL version **16**, region **AWS Asia Pacific (Singapore)**.
2. Open **Connect**, switch **connection pooling off** (the migrations need a direct connection), and note the host, database, user and password.
   The host must not contain `-pooler`.

## 2. Application

1. Create an account on Render with your GitHub login and allow access to the `nexora` repository.
2. **New > Blueprint**, choose the repository. Render reads [render.yaml](../render.yaml) and asks for five values:

| Name | Value |
|---|---|
| `NEXORA_DB_URL` | `jdbc:postgresql://HOST/DATABASE?sslmode=require` with the host and database from Neon. No user or password in it |
| `NEXORA_DB_USER` | the user from Neon |
| `NEXORA_DB_PASSWORD` | the password from Neon |
| `NEXORA_DEMO_PASSWORD` | a new, long password. It opens all four demo accounts, the administrator too, so do not publish it |
| `NEXORA_MANDI_API_KEY` | your key from [data.gov.in](https://www.data.gov.in/user/myaccount), for the real mandi prices. Without it that page stays empty |

   Render asks for these only when the Blueprint is created. On a service that already runs, add a new one under **Environment** in the service.

3. The first start takes several minutes. Then `https://<name>.onrender.com/actuator/health` answers `{"status":"UP"}`.

Visitors can browse without an account, press **Try the demo**, or register their own. For a demonstration of the admin screens, log in yourself.

## Check it

```bash
NEXORA_DEMO_PASSWORD=... node scripts/smoke-test.mjs https://<name>.onrender.com
```
It logs in with the demo accounts, imports the sample file and leaves it there. Do not run the load test against the free plan.

## Cost, logs and access

Both plans cost nothing as long as no payment card or paid plan is added. Render shows the application's log and the health check under
**Logs** and **Events**; set `NEXORA_LOG_FORMAT=logstash` for JSON lines. Visitors reach the site only over HTTPS. The database accepts
only encrypted connections with its password; Neon's free plan has no address filter, so keep that password only in Render.

## Take it down

1. Render: open the Blueprint and delete it, then the `nexora` service (**Settings > Delete**).
2. Neon: **Project settings > Delete project**. This deletes all data and cannot be undone.

## Updates

A merge to `main` goes online when the GitHub checks have passed. To go back, open the service in Render and use **Rollback** on
an earlier deploy. Database migrations are not undone by that.
