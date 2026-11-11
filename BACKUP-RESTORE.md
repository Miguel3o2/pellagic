# Backup and Restore

> Internal runbook. Do not publish.

A backup is only a backup after a restore has been tested. This document covers
the local restore drill, the production restore procedure, retention, and the
data the database does **not** hold.

---

## 1. What is in scope

PostgreSQL is the system of record. A full dump includes:

| Area | Tables |
| --- | --- |
| Accounts and profiles | `users`, `application_profiles` |
| Resumes and applications | `resumes`, `application_runs`, `application_tasks`, `application_run_events`, `application_usage` |
| Tracker | `tracked_jobs`, `tracked_job_events` |
| Sourcing | `sourced_jobs`, `sourced_job_matches` |
| Billing | `subscriptions`, `stripe_webhook_events` |
| AI cost ledger | `ai_composition_usage` |
| Schema history | `flyway_schema_history` |

The database does **not** hold:

- Environment secrets (`JWT_SECRET`, mail and Stripe keys). Keep those in a
  password manager and a sealed offline copy.
- The optional consented training corpus, which lives on a host disk or volume.
  If `TRAINING_CORPUS_ENABLED=true`, back up `TRAINING_CORPUS_DIR` separately.
- Stripe's own records. Stripe is the source of truth for charges and
  subscriptions; the database holds the entitlement mirror.
- Uploaded PDFs/DOCX files. The app stores extracted resume text in `resumes`;
  the original upload is not retained.

Backups contain personal data, password hashes, and session-adjacent records.
Treat a dump as sensitive: encrypt it at rest, restrict access, and delete it
when the retention window ends.

---

## 2. Local restore drill

The local development cluster is on `127.0.0.1:5433` with trust authentication.
The drill is safe to run while the backend is up: `pg_dump` takes a consistent
snapshot, and the script never writes to the source database.

```powershell
npm run backup:drill
# or, with options:
.\tools\backup-restore.ps1 -BackupDir .\backups -KeepScratch
```

The script:

1. Dumps `pelagic` with `pg_dump -Fc` into `%TEMP%\pelagic-backup-drill`.
2. Creates a scratch database named `pelagic_restore_drill`.
3. Restores the dump with `pg_restore --clean --if-exists --no-owner
   --no-privileges --exit-on-error`.
4. Compares the row count of **every base table in the `public` schema** between
   the source and the restored copy.
5. Drops the scratch database, unless `-KeepScratch` is passed.

A passing run looks like this:

```text
Backing up pelagic from 127.0.0.1:5433 ...
Backup written: C:\Users\...\pelagic-20261111-111229.dump (1,843.1 KB)
Creating scratch database pelagic_restore_drill ...
Restoring into pelagic_restore_drill ...
Restore drill passed: 15 tables and every row count match in 3.0s.
Backup retained at C:\Users\...\pelagic-20261111-111229.dump
Dropping scratch database pelagic_restore_drill ...
```

The table list is generated from `information_schema`, so a new migration is
covered without editing the script. A row-count mismatch prints a diff and exits
non-zero.

### Options and safeguards

| Option | Purpose |
| --- | --- |
| `-BackupDir <path>` | Keep the dump somewhere other than `%TEMP%` |
| `-KeepScratch` | Leave the restored database for inspection |
| `-Force` | Allow a non-local host; required for a deliberate remote drill |
| `-HostName`, `-Port`, `-Database`, `-User` | Target a different local cluster |

The script refuses a non-local host without `-Force`, refuses a scratch name
that is not a simple identifier, and refuses to use the source database name as
the scratch name. It does not accept a password on the command line; for a remote
host, use `PGPASSWORD` or a `.pgpass` file, and an admin role with `CREATEDB`.

### What the local drill does not prove

- It does not test point-in-time recovery; it tests a logical dump and restore.
- It does not restore the optional training corpus volume.
- It does not prove the managed provider's snapshot retention or restore speed.
- It uses the local superuser, not the production application role.

Run the production drill below for those.

---

## 3. Production restore drill

Do this before launch and then at least quarterly, or after any provider change.

1. **Pick a recovery point.** Use the latest automated snapshot, or a
   point-in-time timestamp a few minutes before a known change.
2. **Restore into a new database or instance.** Never restore over production.
   On a managed provider, use the dashboard's restore-to-new-instance action.
3. **Point a staging service at the restored copy.** Use staging secrets, not
   production secrets. Turn the scheduler and real mail off.
4. **Verify the restore:**
   - Flyway history is present and the latest version matches the source.
   - The critical row counts match: `users`, `tracked_jobs`, `sourced_jobs`,
     `sourced_job_matches`, `application_runs`, `subscriptions`.
   - A test account can sign in, so the password hashes survived.
   - One evaluation and one tracker save work.
   - `GET /api/health/ready` returns `200` with `"database":"up"`.
5. **Record the drill:** date, backup id or timestamp, restore target, row
   counts, time to restore, and anything that went wrong.
6. **Delete the restored instance** after the drill. Keep the record, not the
   data.
7. **If this is a real incident,** freeze writes first, restore, verify, switch
   the service, then document the data-loss window.

### Generic commands

Use the provider's console where possible. The logical path is:

```powershell
$env:PGPASSWORD = '<admin password>'
pg_dump -h <source-host> -p 5432 -U <admin> -d <db> -Fc -f .\backups\pelagic-<date>.dump

createdb -h <target-host> -p 5432 -U <admin> pelagic_restore
pg_restore -h <target-host> -p 5432 -U <admin> -d pelagic_restore `
  --clean --if-exists --no-owner --no-privileges --exit-on-error `
  .\backups\pelagic-<date>.dump

psql -h <target-host> -p 5432 -U <admin> -d pelagic_restore `
  -c "select count(*) from users;"
```

For a remote host, require TLS (`sslmode=require`) and do not put the password
in shell history. The local script can target a remote host with `-Force`, but
the provider's snapshot restore is faster and captures the whole cluster.

### Render specifics

- Use a paid PostgreSQL plan. The free plan is not a production database.
- Confirm the current backup schedule, retention, and point-in-time recovery
  window in the Render dashboard and docs; plans change.
- Restore from the dashboard into a **new** database, then point a staging
  service at it. Do not repoint production until the restore is verified.
- The optional training corpus disk is separate from the database backup.
  Snapshot or copy it on the same schedule if it is enabled.
- Keep an off-provider copy. A weekly encrypted `pg_dump` to object storage
  (S3/R2/B2) means a provider account or billing problem is not the only copy.
  Test that restore path too.

---

## 4. Schedule, retention, and targets

| Item | Target |
| --- | --- |
| Automated database backup | Daily |
| Point-in-time recovery | Enabled if the plan supports it |
| Off-provider logical dump | Weekly, encrypted |
| Daily retention | 7 days |
| Weekly retention | 4 weeks |
| Monthly retention | 12 months, or the legal/contract minimum |
| Before a risky migration | On-demand snapshot |
| Local drill | Monthly |
| Production restore drill | Quarterly |
| RPO (acceptable data loss) | ≤ 24 h with daily snapshots; ≤ 5 min with PITR |
| RTO (time to restore) | ≤ 1 h for a managed restore; ≤ 4 h for an off-provider logical restore |

If a target is missed, treat it as an incident and fix the gap before launch.

---

## 5. Security and privacy

- Encrypt backups at rest. Use the provider's encryption plus client-side
  encryption for off-provider copies.
- Restrict backup access to the smallest set of administrators.
- Do not download a production dump to a laptop unless the drill requires it.
  If you do, delete it afterwards and never commit it.
- Backups contain personal data. A deleted account may remain in old backups
  until the retention window expires; say so in the privacy policy and honor
  deletion requests within the stated window.
- Rotate any secret that was exposed during a restore into an untrusted
  environment.
- Keep the backup encryption key separate from the backup storage account.

---

## 6. Checklist

- [ ] Automated daily backups are enabled and retention is confirmed.
- [ ] Point-in-time recovery is enabled if the plan supports it.
- [ ] An encrypted off-provider copy is configured.
- [ ] `npm run backup:drill` passes locally.
- [ ] A production restore into a new instance has been completed and timed.
- [ ] Critical table counts and a sign-in were verified after the restore.
- [ ] The drill record includes the backup id, RTO, and result.
- [ ] The training corpus volume is backed up separately if it is enabled.
- [ ] Backup access is restricted and the encryption key is stored separately.
- [ ] The privacy policy's deletion/retention wording matches the real schedule.
