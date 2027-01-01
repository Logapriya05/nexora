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

### Waking the site

While the site sleeps, Render may answer a request with its own 502 (header `x-render-routing: no-deploy`) and not start the site. Render does
not document when. Measured with GitHub's machines on the night of 2026-12-31, always after the site had slept:

| Who knocked | Result |
|---|---|
| One Ubuntu machine, every 20 s for 4 minutes, then every 2 s | 101 times 502 in the worst round, so knocking faster does not help |
| One Ubuntu machine for 1 minute, then one macOS machine | Ubuntu failed in 7 rounds; macOS then woke the site in all 7, after at most 2 refusals |

Most Ubuntu machines are in Microsoft's Azure; the few in Amazon's data centres (`us-west-2`) got in as well. So the sender seems to matter,
but that is a conclusion from these runs, not something Render states. [mandi-prices.yml](../.github/workflows/mandi-prices.yml) therefore runs on macOS,
which is free for a public repository. GitHub still starts it hours late; the application accepts that until the source drops the day.

### What runs there, and what does not

| Part | Live site | How to see it |
|---|---|---|
| Application, React pages, PostgreSQL | yes | the site itself |
| Real mandi prices | yes, every evening | page "Government prices" |
| Simulated catalog and demo without signing up | yes (`NEXORA_SHOWCASE=true`) | "Try the demo" |
| Redis cache | no | `docker compose --profile extras up -d` and `NEXORA_REDIS_URL` |
| Prometheus and Grafana | no | `docker compose --profile monitoring up -d` and `NEXORA_METRICS_TOKEN` |

The optional parts are tested in every CI run with a real Redis container, and tried by hand with Grafana. They need more memory than the free plan has.

## 1. Database

1. Create an account and a project on Neon. PostgreSQL version **16**, region **AWS Asia Pacific (Singapore)**.
2. Open **Connect**, switch **connection pooling off** (the migrations need a direct connection), and note the host, database, user and password.
   The host must not contain `-pooler`.

## 2. Application

1. Create an account on Render with your GitHub login and allow access to the `nexora` repository.
2. **New > Blueprint**, choose the repository. Render reads [render.yaml](../render.yaml) and asks for eight values:

| Name | Value |
|---|---|
| `NEXORA_DB_URL` | `jdbc:postgresql://HOST/DATABASE?sslmode=require` with the host and database from Neon. No user or password in it |
| `NEXORA_DB_USER` | the user from Neon |
| `NEXORA_DB_PASSWORD` | the password from Neon |
| `NEXORA_DEMO_PASSWORD` | a new, long password for `demo@nexora.local` only |
| `NEXORA_REVIEWER_PASSWORD` | another one, for `reviewer@nexora.local` |
| `NEXORA_PARTNER_PASSWORD` | another one, for `partner@nexora.local` |
| `NEXORA_ADMIN_PASSWORD` | another one, for `admin@nexora.local` |
| `NEXORA_MANDI_API_KEY` | your key from [data.gov.in](https://www.data.gov.in/user/myaccount), for the real mandi prices. Without it that page stays empty |

   Render asks for these only when it creates the service. A service that already runs ignores `sync: false` names added to `render.yaml` later:
   add them by hand under **Environment** in the service.

   The four account passwords must all be different. Each variable only gives its account a first password; without it, that account cannot log in.
   Once a password is stored, the variable has no effect. To change a stored one, use the account's own page ([running.md](running.md#accounts)).

3. The first start takes several minutes. Then `https://<name>.onrender.com/actuator/health` answers `{"status":"UP"}`.

Visitors can browse without an account, press **Try the demo**, or register their own. For a demonstration of the admin screens, log in yourself.

## Check it

```bash
NEXORA_DEMO_PASSWORD=... NEXORA_REVIEWER_PASSWORD=... NEXORA_ADMIN_PASSWORD=... node scripts/smoke-test.mjs https://<name>.onrender.com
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

### From the shared password to separate ones

Earlier versions gave all four demo accounts the one `NEXORA_DEMO_PASSWORD`, and set it again at every start. The new version keeps the
passwords that are stored, so on a site that already runs all four stay the same until you change them. In this order:

1. Merge, and wait until the new version is live. The earlier version would undo a password change at its next start.
2. Delete `NEXORA_DEMO_PASSWORD` under **Environment**, deploy that change, and do not enter the old password again. The three new variables are
   not needed for accounts that already have a password.
3. Change the password of each account on its own page, `admin@nexora.local` first.

After that, do not use **Rollback** to a deploy from before the separate passwords. Render also
[brings back the variables of that deploy](https://render.com/docs/rollbacks), so the old code would give all four accounts the old shared password
again, even though the variable was deleted. Correct a problem with a new commit instead. If it did happen,
switch automatic deploys back on (a rollback turns them off) and start again at step 1.
