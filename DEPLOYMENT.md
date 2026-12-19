# Production deployment: college server

This is the **production** branch. It runs the GCES Placement Portal on the college's own server.

| | Sandbox (testing) | Production (real students) |
|---|---|---|
| Branch | `main` | `production` |
| Website | Vercel: placement-cell-sandbox.vercel.app | College server, behind Caddy (HTTPS) |
| API | Render | College server (Docker) |
| Database | Neon | PostgreSQL in Docker on the college server |
| Mobile app | APK on GitHub Releases, tags `mobile-b…` (1.2.x), updates itself | **Google Play** (2.0.x), updated by Play |
| Deploys | Automatically on every push to `main` | `deploy/deploy.sh` on the server, or by itself through `auto-update.sh` |

## 1. Rules

### Branches and releases
1. **Develop and test on `main`.** Every change goes to the sandbox first and is tested there.
2. **Production only gets tested code.** To release, merge `main` into `production`:
   `git checkout production && git merge main && git push`. Never commit feature work straight to `production`.
3. **Never force-push `production`**, and never rewrite its history.
4. Production-only files live only on this branch: `deploy/`, `DEPLOYMENT.md`, `.github/workflows/mobile-release-prod.yml`. Merging `main` in keeps them.
5. Release during quiet hours. Do not release during a live drive or an application deadline.

### Secrets
6. Secrets live only in `deploy/.env` on the server: `chmod 600`, owned by the deploy user. Never commit them, never paste them in chat or a ticket, never put them in the frontend.
7. The production `JWT_SECRET`, `POSTGRES_PASSWORD` and admin password must differ from the sandbox ones. Generate them on the server with `openssl rand -base64 48`.
8. Changing `JWT_SECRET` signs every user out. Changing `POSTGRES_PASSWORD` after the first start needs `ALTER USER` inside Postgres as well.

### Data
9. Production data is real student data. Never copy it to the sandbox or to a laptop, and never test with real students' accounts.
10. Never run `docker compose down -v` or `docker volume rm` on production. That deletes the database and the uploads.
11. Backups run every day, and `deploy.sh` also takes one before each update. Copy them off the server (another disk or cloud) at least weekly, and test a restore once a term.
12. `APP_DATA_INIT_ENABLED` stays `false`: no demo data in production. The first admin is created from `DEFAULT_ADMIN_*` only on an empty database and must change the password at first login.
13. Do not edit the database by hand. Use the admin website. If an SQL fix is unavoidable, take a backup first.

### Server
14. Only ports 80 and 443 (Caddy) are open to the internet, plus SSH. Postgres and the API are never published. Firewall: `ufw allow OpenSSH; ufw allow 80; ufw allow 443; ufw enable`.
15. SSH with keys only. Turn off password and root login. Keep the OS updated (`unattended-upgrades`).
16. Minimum server: 2 vCPU, 4 GB RAM (8 GB recommended), 40 GB disk, Ubuntu 22.04/24.04 LTS, Docker Engine 24+ with the compose plugin.
17. Use a real domain with HTTPS for production (`SITE_ADDRESS=placement.<college>.edu.in`). Without HTTPS, browsers and Android treat logins as insecure.

### Mobile app
18. The production app ships **only through Google Play**. GitHub Actions ("Mobile app release (Google Play)") builds a signed `.aab` (`bundlePlay`) from `production` whenever `mobile/` changes, using the repo variables `PROD_API_URL` and `PROD_WEB_HOST`. The Play build has no self-updater and no install-packages permission, as Play policy requires.
19. **First release, by hand:** Play Console > create app `com.gces.placement.student` > turn on Play App Signing and keep the existing release key as the **upload key** > download the `.aab` from the workflow run's artifacts > upload it to Internal testing > fill in the store listing, **privacy policy URL**, **Data safety** form (name, email, phone, register number, academic records; data is encrypted in transit; users can ask for deletion), content rating and target audience > promote to Production.
20. **Later releases:** add the secret `PLAY_SERVICE_ACCOUNT_JSON` (a Play Console service account with release rights) and each build lands in Internal testing as a draft. Check it on a phone, then promote it in Play Console. Without that secret, upload the artifact by hand.
20a. The same workflow also publishes **"Production app 2.0.x (college server)"** as an APK on GitHub Releases (tag `mobile-prod-b…`). It is for staff/test phones and for students until the Play listing is live; it updates itself through Profile > Check for updates. It installs over the sandbox app, and must be uninstalled before installing from Play.
21. Every upload needs a higher version code. The workflow uses 2000 + run number, so never reuse or lower it, and never build Play releases on a laptop.
22. The upload key in `C:\Users\User\.gces-placement-release\` and the GitHub secrets is irreplaceable without a Google support request. Keep two offline copies. Never commit it.
23. Phones that have the sideloaded sandbox APK must uninstall it before installing from Play: Play re-signs the app with Google's key, so the two cannot update each other.

## 2. First-time setup (on the server)

```bash
# 1. Docker
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker $USER    # log out and back in

# 2. Code (production branch)
sudo mkdir -p /opt/gces-placement && sudo chown $USER /opt/gces-placement
git clone -b production https://github.com/mukesh-offll-dev/Placement_website.git /opt/gces-placement
cd /opt/gces-placement/deploy

# 3. Settings
cp .env.production.example .env && chmod 600 .env
nano .env                         # fill every value; no CHANGE_ME left

# 4. Start
chmod +x *.sh
./deploy.sh --no-pull

# 5. Daily backup at 02:30 and (optional) auto-deploy every 5 minutes
( crontab -l 2>/dev/null; \
  echo "30 2 * * * /opt/gces-placement/deploy/backup.sh >> /var/log/gces-placement-backup.log 2>&1"; \
  echo "*/5 * * * * /opt/gces-placement/deploy/auto-update.sh" ) | crontab -
```

Then:
1. Open `PUBLIC_URL`, go to `/admin/login`, sign in with `DEFAULT_ADMIN_EMAIL` / `DEFAULT_ADMIN_PASSWORD` and set a new password.
2. Create the departments, faculty advisors and placement officers.
3. Add students.

## 3. Everyday operations

| Task | Command (in `/opt/gces-placement/deploy`) |
|---|---|
| Update to the latest `production` | `./deploy.sh` |
| Status | `docker compose -f docker-compose.prod.yml --env-file .env ps` |
| Logs | `docker compose -f docker-compose.prod.yml --env-file .env logs -f --tail=200 backend` |
| Restart the API | `docker compose -f docker-compose.prod.yml --env-file .env restart backend` |
| Back up now | `./backup.sh` |
| Health check | `curl -s $PUBLIC_URL/api/health` |

### Restore a backup
```bash
C="docker compose -f docker-compose.prod.yml --env-file .env"
$C stop backend
$C exec -T postgres pg_restore -U placement -d placement_cell --clean --if-exists < /var/backups/gces-placement/db-YYYYMMDD-HHMMSS.dump
$C run --rm -T --entrypoint sh backend -c "rm -rf /app/uploads/* && tar -C /app -xzf -" < /var/backups/gces-placement/uploads-YYYYMMDD-HHMMSS.tar.gz
$C start backend
```

### Roll back a bad release
```bash
git log --oneline -5                 # find the last good commit
git checkout <good-commit> && ./deploy.sh --no-pull
# then fix on main, merge to production, and: git checkout production && ./deploy.sh
```
If the bad release changed the database, restore the backup that `deploy.sh` took just before it.
