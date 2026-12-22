# AquaGuard — Water Leakage & Wastage Reporting Platform

A Spring Boot and MySQL application for reporting, triaging, and resolving water leaks. The public report and tracking workflows work without an account; administration and technician actions use session-based roles.

## Run with Docker

1. Install Docker Desktop and run `docker compose up --build`.
2. Open `http://localhost:8080`.
3. Demo accounts (change these before deployment):
   - Admin: `admin@aquaguard.local` / `AdminDemo123!`
   - Technician: `maya@aquaguard.local` / `TechDemo123!`
   - Technician: `liam@aquaguard.local` / `TechDemo123!`

Docker Compose starts MySQL, creates `aquaguard_db`, waits for the database health check, and launches the app. A persistent volume holds database data; uploaded images are stored in the app's `uploads` directory.

## Run locally

Requires Java 17+, Maven (or the included `mvnw.cmd`), and MySQL. Create a database/user, then set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` as needed. Run `.\mvnw.cmd spring-boot:run` from PowerShell and open `http://localhost:8080`.

Useful environment variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | local MySQL `aquaguard_db` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `aquaguard` / `aquaguard` | Database credentials |
| `ADMIN_PASSWORD` | `AdminDemo123!` | Initial seeded admin password |
| `TECHNICIAN_PASSWORD` | `TechDemo123!` | Initial seeded technician password |
| `SEED_ENABLED` | `true` | Add demo users, zones and reports when tables are empty |
| `UPLOAD_DIR` | `uploads` | Image storage directory |

Set strong passwords, configure TLS and backups, and disable demo seeding for production. The application uses same-origin requests; it does not require permissive CORS.


[![Live Demo](https://img.shields.io/badge/Live%20Demo-AquaGuard-0077b6?style=for-the-badge&logo=google-chrome&logoColor=white)](https://aquaguard.duckdns.org)


## Workflows

- `index.html`: submit a quick report using a saved zone or a custom location, set a custom pin by map click/GPS, attach an image, upvote a duplicate active ticket, and track status by code.
- `admin.html`: review KPIs, map, charts, tickets, assign technicians, print zone QR cards, and export a PDF sustainability audit.
- `technician.html`: view assigned work, submit after-photo proof for admin verification, and handle redo requests with the admin's review note.
- Admins can inspect before/after photos, approve verified repairs, or send proofs back for redo from the command dashboard.
- Public QR links use `/?zone=<zone-slug>`.
- The frontend defaults to the Water-Tech Light palette; the navbar toggle switches to a saved Dark theme.
- Report confirmations include copyable ticket links; recent tickets are saved locally on the current device and can be reopened through `/?track=<tracking-code>`.

## API overview

- `GET /api/zones`, `POST /api/reports`, `GET /api/reports/{trackingCode}`, `POST /api/reports/{trackingCode}/upvote`
- `GET /api/admin/dashboard`, `GET /api/admin/reports`, `GET /api/admin/technicians`, `POST /api/admin/reports/{id}/assign`
- `GET /api/technician/reports`, `PATCH /api/technician/reports/{id}/status`, `POST /api/technician/reports/{id}/resolve`
- `POST /api/auth/register`
