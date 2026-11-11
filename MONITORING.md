# Monitoring and Alerts

> Internal runbook. Do not publish.

The goal is to find a broken deploy or a dead database before a user does, and to
know which channel to check first. This is a small product with one operator, so
the setup is deliberately boring: two health endpoints, one external uptime
monitor, a short list of alerts, and a written incident path.

---

## 1. Health endpoints

| Endpoint | What it answers | Success | Failure | Used by |
| --- | --- | --- | --- | --- |
| `GET /api/health` | Is the process alive? | `200 {"status":"ok","timestamp":"..."}` | no response / 5xx | Render health check, load balancer |
| `GET /api/health/ready` | Can the app reach the database? | `200 {"status":"ok","timestamp":"...","database":"up"}` | `503 {"status":"degraded","database":"down"}` | external uptime monitor |

`/api/health` deliberately does **not** query the database. A transient database
blip should not make the host restart a healthy JVM. `/api/health/ready` is the
check that should page you; it runs `select 1` and fails closed with `503`.

Use the liveness path as the Render health check. Use the readiness path for
uptime monitoring and dashboards.

```powershell
curl.exe -i https://your-domain.example/api/health
curl.exe -i https://your-domain.example/api/health/ready
```

---

## 2. Uptime checks

Use an external service (Better Stack, UptimeRobot, Pingdom, Checkly, or
equivalent) from at least two regions. Do not rely only on the host's own
monitor; a host-level monitor cannot report that the host is down.

| Check | URL | Interval | Alert after |
| --- | --- | --- | --- |
| Readiness | `https://<domain>/api/health/ready` | 60 s | 2 consecutive failures (2 min) |
| Liveness | `https://<domain>/api/health` | 60 s | 2 consecutive failures |
| Site | `https://<domain>/` | 5 min | 2 consecutive failures |

For readiness, use a **keyword check** for `"database":"up"`, not just a 200.
A proxy or a cached page can return 200 while the API is degraded.

Do not point the uptime monitor at authenticated routes. The deployment smoke
test covers those with an account you control:

```powershell
npm run smoke:deploy -- https://your-domain.example
# optional authenticated checks:
$env:SMOKE_EMAIL = 'smoke@your-domain.example'
$env:SMOKE_PASSWORD = '<password>'
npm run smoke:deploy -- https://your-domain.example
```

The smoke test is read-only. It checks liveness, readiness, the SPA, the runtime
config, anonymous rejection on a protected route, `robots.txt`, and the browser
hardening headers.

If the uptime provider itself is a single point of failure, add a second provider
or a scheduled job that reports to Healthchecks.io. A monitor that only runs on
the host is not a monitor.

---

## 3. Alerts

Route P1 to a phone you will actually answer. P2 can go to email or a team
channel. Do not page on every stack trace.

### P1 — wake up

- Readiness failing for 2 minutes.
- The site or API is unreachable.
- 5xx rate above 5% for 5 minutes.
- Database unreachable, storage full, or connection pool exhausted.
- A deploy is in a restart loop.

### P2 — same day

- 5xx rate above 1% for 10 minutes.
- p95 latency above 2 seconds for 10 minutes.
- Database connections above 80% of the maximum.
- Database or disk storage above 80%.
- Failed Stripe webhook deliveries for 15 minutes.
- Mail bounce or complaint rate above 2%.
- The last successful backup is older than 26 hours.
- A restore drill is more than 100 days old.

### P3 — weekly review

- A spike in failed sign-ins (possible credential stuffing).
- One sourcing board failing repeatedly while the rest succeed.
- AI cost ledger approaching the daily cap.
- Rate-limit rejections rising.
- A new exception pattern in the logs.

Keep alert noise low. If an alert fires and nothing is wrong, fix the threshold or
delete the alert; a channel that cries wolf gets ignored.

---

## 4. Dashboards

Watch these during the first 48 hours and in the weekly review:

- **Host:** CPU, memory, request rate, 5xx rate, p95 latency, restarts.
- **PostgreSQL:** connections, CPU, storage, IOPS, slow queries, replication lag
  if a replica exists.
- **Stripe:** webhook delivery failures, failed payments, disputes.
- **Mail:** delivery rate, bounces, complaints, spam-folder reports.
- **Product:** signups, verified accounts, evaluations, tracker saves, paid
  conversions. Use aggregate counts, not individual resume content.
- **AI:** spend per day, requests per user, cap hits. The AI ledger is separate
  from the application quota; watch both.
- **Sourcing:** boards succeeded/failed, new and updated postings, last refresh
  time.

---

## 5. Logs

- Prefer structured logs with a request id.
- Never log passwords, JWTs, Stripe secrets, full resume text, or email bodies.
- Retain logs for 30 days, or the longest period the host plan allows.
- Add a log drain (Better Stack, Datadog, Grafana Cloud, or equivalent) if the
  host's retention is short. Redact personal data before shipping logs off-host.
- Alert on `ERROR`/`Exception` patterns, but do not page on every occurrence.
- Keep the deploy log for each release so a rollback has a known-good target.

---

## 6. Incident runbook

1. **Confirm the alert.** Check `/api/health/ready` and `/api/health` from
   outside the host. A single failed check is not an incident.
2. **Readiness down, liveness up.** The app is running but cannot reach the
   database. Check the database status, connections, storage, and recent
   migrations. Do not restart the app first.
3. **Both down.** Check the host, the last deploy, and the logs. If the timing
   matches a deploy, roll back to the previous image tag.
4. **Database down.** Follow [`BACKUP-RESTORE.md`](BACKUP-RESTORE.md). Freeze
   writes before a restore, restore into a new instance, verify, then switch.
   Never restore over production without a verified backup.
5. **Stripe webhooks failing.** Check the signing secret, the endpoint URL, and
   Stripe's delivery log. Replay events from the Stripe dashboard after the fix.
6. **Mail failing.** Check the provider status, API key, sender domain, and
   SPF/DKIM/DMARC. A sign-up that cannot verify its email is a broken sign-up.
7. **Communicate.** Put a short notice on the site or status page. Say what is
   affected and when you will update next. Do not promise a fix time you cannot
   meet.
8. **Afterwards.** Write a short incident note: timeline, cause, fix, and one
   follow-up. Rotate any secret that was exposed.

---

## 7. Service targets

These are targets for a solo launch, not contractual promises. Publish only what
you can measure.

| Target | Value |
| --- | --- |
| Monthly availability | 99.5% (about 3.6 hours of downtime) |
| Read API latency | p95 under 1 second |
| Evaluation latency | p95 under 3 seconds (measure before promising) |
| 5xx rate | under 1% |
| Backup success | every day |
| Restore drill | quarterly |
| Readiness alert response | within 15 minutes during launch weeks |

Review the targets after the first month of real traffic. If they are far off,
either fix the bottleneck or change the target honestly.

---

## 8. First 48 hours after launch

- [ ] Every alert reaches the phone or inbox you actually use.
- [ ] Check readiness every hour for the first day.
- [ ] Send a test sign-up to Gmail and Outlook; check spam and headers.
- [ ] Make one real low-value Stripe purchase and confirm the webhook.
- [ ] Watch database connections and storage.
- [ ] Read the error log for new exceptions.
- [ ] Keep the previous image tag ready for rollback.
- [ ] Confirm the backup ran and record the time.
- [ ] Run `npm run smoke:deploy -- https://<domain>` after every deploy.

---

## 9. Checklist

- [ ] Render health check is `/api/health` (liveness, not readiness).
- [ ] External uptime monitor checks `/api/health/ready` with a keyword match.
- [ ] P1 alerts go to a phone; P2 alerts go to email or a team channel.
- [ ] Database storage and connection alerts are configured.
- [ ] Stripe webhook failure alerts are configured.
- [ ] Mail bounce and complaint alerts are configured.
- [ ] Backup failure and restore-drill-overdue alerts are configured.
- [ ] Log retention is confirmed; a log drain is configured if needed.
- [ ] The incident runbook has been read by the on-call person.
- [ ] The escalation path is written down, even if it is just you.
