# Running WAVE for large offices

## Measured
Two CPU cores on a laptop (roughly a t3.small, which is likely slower once its CPU credits run out):
about **15 sign-ins per second**; 400 at once had a median wait of 11 s. Password checking is the limit.
20,000 sign-ins at the same moment would take over 20 minutes on one such server.

Estimate (not load-tested): 20,000 sign-ins within one minute is about 330 per second, so roughly
6 servers with 8 vCPU each (compute type, e.g. c7i.2xlarge), scaled down outside peak hours.
Load-test the real setup before relying on these numbers.

## What is needed in AWS (ap-south-1)
| Part | Purpose |
|---|---|
| Application Load Balancer + certificate (ACM) | HTTPS on 443, spreads requests |
| Auto Scaling group, 2+ WAVE servers in two zones | survives a server failing |
| RDS MySQL (Multi-AZ) | one database for all servers |
| ElastiCache Redis | shared sign-ins, caches, login counters, live messages |
| EFS shared folder | uploaded documents and report files |

Target group: port 8080, health check `GET /healthz`, **stickiness on** (upload progress and report jobs
stay in one server's memory). Load balancer idle timeout 120 s or more. Servers accept 8080 only from the
load balancer's security group.

Each server: the settings at the end of `deploy/application.properties.server.example`; the same
`app.remember-me.key`, the same `WAVE_SECRET_KEY` / `~/.wave/secret.key`, and the same shared folders for
`app.project-documents.storage-path` and `wave.uploads.dir`.

## Redis mode: tested on a laptop (2026-12-21)
Two WAVE copies, one Redis 7: sign-in, form tokens, notices, sign-out, login counts, settings and live typing
messages were shared between them.

- **Nobody can sign in while Redis is down** (pages fail within seconds and work again when it returns). Use
  ElastiCache with a replica and automatic failover.
- `/healthz` checks the database only, so servers stay in service during a Redis outage.
- Online/offline dots in Messages only reflect people on the same server.
- Not tested: the AWS load balancer, ElastiCache with TLS, or load on more than one server.

## Login limits (per 15 minutes unless said)
| Setting `wave.limit.*` | Default |
|---|---|
| `account-per-browser` tries for one account from one computer | 5 |
| `account` tries for one account from anywhere | 30 |
| `browser-per-minute` / `browser-failures` | 20 / 20 |
| `ip-per-minute` / `ip-failures` (a whole office shares one IP) | 1200 / 300 |
| `unknown-browser-per-minute` (no WAVE cookie) | 30 |

A successful sign-in clears that account's count. "Computer" means a signed browser cookie: web pages cannot
read hardware IDs. Clearing cookies gets a new one, which is why the account and IP limits also apply.
These limits do not stop a large network flood: put AWS WAF (rate-based rule) on the load balancer for that.
