# Prompt for the server agent

Give the server agent everything between the lines, together with the filled-in `.env` file
(based on `deploy/.env.production.example`). Fill in the three placeholders first.

---

You are deploying the **GCES Placement Portal** to production on this server. Work carefully, step by step, and report what you did at the end.

**Inputs**
- Repository: `https://github.com/mukesh-offll-dev/Placement_website.git`, branch **`production`** (never `main`, which is the sandbox).
- Domain: `<DOMAIN, e.g. placement.gces.edu.in>`. Its DNS A record must point to this server's public IP.
- Install folder: `/opt/gces-placement`
- An environment file I am giving you. It holds secrets.

**Read first:** after cloning, read `DEPLOYMENT.md` and follow its rules. In particular:
- Never print, log, commit or echo the secrets.
- Never publish Postgres or the backend port.
- Never run `docker compose down -v` or delete volumes.

**Steps**
1. **Check the server:** OS (Ubuntu 22.04/24.04 expected), CPU, RAM (at least 4 GB), free disk (at least 20 GB), and whether ports 80/443 are free (`ss -ltnp`). If something else uses 80/443 (Apache, nginx), stop and ask me before changing it.
2. **Install** Docker Engine and the compose plugin if they are missing (`curl -fsSL https://get.docker.com | sh`), plus `git`. Enable Docker at boot.
3. **Firewall:** `ufw allow OpenSSH`, `ufw allow 80/tcp`, `ufw allow 443/tcp`, `ufw enable`. Do not lock yourself out of SSH.
4. **Clone:** `git clone -b production <repo> /opt/gces-placement`.
5. **Settings:** save the env file I gave you as `/opt/gces-placement/deploy/.env` with `chmod 600`.
   - Verify that `SITE_ADDRESS=<DOMAIN>` and `PUBLIC_URL=https://<DOMAIN>`.
   - Verify there are no `CHANGE_ME` values and that `JWT_SECRET` and `POSTGRES_PASSWORD` are long and random. If any is missing, generate it with `openssl rand -base64 48` and tell me which ones you generated, without showing the values.
   - If `FIREBASE_SERVICE_ACCOUNT_JSON` is present, check that it is a single line in single quotes.
6. **Start:** `cd /opt/gces-placement/deploy && chmod +x *.sh && ./deploy.sh --no-pull`. The first build takes 5–10 minutes.
7. **Verify:**
   - `curl -fsS https://<DOMAIN>/api/health` returns OK.
   - `https://<DOMAIN>/` loads the website with a valid HTTPS certificate.
   - `https://<DOMAIN>/admin/login` shows the admin login.
   - `docker compose -f docker-compose.prod.yml --env-file .env ps` shows every service running, with the backend healthy.
   - Confirm that ports 5432 and 8080 are NOT reachable from outside.
8. **Cron jobs** for the deploy user:
   - Daily backup: `30 2 * * * /opt/gces-placement/deploy/backup.sh >> /var/log/gces-placement-backup.log 2>&1`
   - Auto-deploy: `*/5 * * * * /opt/gces-placement/deploy/auto-update.sh`
   - Make sure the log files are writable.
   - Run `./backup.sh` once by hand and confirm the dump file exists.
9. **Hardening:** enable `unattended-upgrades`, and Docker log rotation (`/etc/docker/daemon.json`: `{"log-driver":"json-file","log-opts":{"max-size":"20m","max-file":"5"}}`, then restart Docker).
10. **If something fails:** show the last 80 lines of `docker compose ... logs backend` (or of the failing service), find the cause, and fix it. Do not edit application code. If the fix needs a code change, stop and tell me exactly what is wrong.

**Report back:**
- The site URL and API health result.
- Container status.
- The backup location and the cron entries.
- Which secrets (if any) you generated (names only).
- Anything you could not do.

Do NOT log in to the admin account and do NOT create any users; I will do that myself.

---

## After the agent finishes (you)
1. Open `https://<DOMAIN>/admin/login`, sign in with `DEFAULT_ADMIN_EMAIL` / `DEFAULT_ADMIN_PASSWORD`, and set a new password.
2. On GitHub: Settings > Secrets and variables > Actions > **Variables**. Add:
   - `PROD_API_URL` = `https://<DOMAIN>/api`
   - `PROD_WEB_HOST` = `<DOMAIN>`

   Then run Actions > "Mobile app release (Google Play)" > Run workflow (branch `production`). Download the `.aab` from the run's artifacts and upload it in Play Console (first time by hand; see DEPLOYMENT.md rules 18–23). The API must be on HTTPS before you do this.
3. In EmailJS / Firebase, nothing changes. In the EmailJS template, links use `PUBLIC_URL` automatically.
