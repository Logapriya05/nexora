# Back up and restore the database

Everything lives in PostgreSQL. Most of it can be made again: the demo data comes from the migrations and the simulated prices from a formula.
**The mandi prices cannot**: the government feed offers only the current day. Neither can the accounts, lists and alerts of real users.

Nothing makes backups by itself. On the live site Neon's free plan lets you go back [at most 6 hours](https://neon.com/docs/introduction/history-window),
which helps against a mistake just made, not against a lost project. So make a copy now and then, and before a risky migration.

## The local database

```bash
docker exec nexora-db pg_dump -U nexora -Fc --no-owner --no-acl -f /tmp/nexora.dump nexora
docker cp nexora-db:/tmp/nexora.dump nexora.dump
```
`-Fc` is PostgreSQL's own compressed format. The application may keep running: the copy shows one moment. The file is written inside the container
because PowerShell can damage binary output that is redirected with `>`.

## The live database

The same program reads it from the laptop. Host, user, database and password are on the **Connect** page of Neon (connection pooling off).
```bash
docker exec -it nexora-db pg_dump -h HOST -U USER -W -Fc --no-owner --no-acl -f /tmp/live.dump DATABASE
docker cp nexora-db:/tmp/live.dump nexora-live.dump
```
`-W` asks for the password, so that it does not stay in the history of the terminal.

The file holds email addresses and password hashes. Keep it out of Git and shared folders, and delete old ones: someone who deleted
their account is still in copies made before (DECISIONS.md D51).

## Restore, always into a new database

```bash
docker cp nexora.dump nexora-db:/tmp/nexora.dump
docker exec nexora-db createdb -U nexora nexora_restored
docker exec nexora-db pg_restore -U nexora --no-owner --exit-on-error --single-transaction -d nexora_restored /tmp/nexora.dump
```
The old database stays untouched until the new one is checked. `--single-transaction` leaves either everything or nothing.
Then start the application with `NEXORA_DB_URL` pointing to `nexora_restored` and look at the start page and your lists. Flyway compares the migrations
at the start and refuses a database that does not fit. Accounts that were deleted after the copy are back and have to be deleted again.

## Tested

On 2026-12-23, in containers of the same image (`postgres:16-alpine`), with the demo catalog and 31,451 price observations:

| Step | Result |
|---|---|
| Copy | 0.3 s, a file of 0.3 MB |
| Restore into a new database | 0.5 s |
| Rows of every table, contents of all prices, number of constraints and indexes, position of the id counters | the same in both |
| Application started on the restored database | healthy, no migration needed, products are listed |

Not tested: a copy of the live database, which only its owner can make.
