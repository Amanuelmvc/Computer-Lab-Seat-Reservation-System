# Computer Lab Seat Reservation System

## Project Description

This Java program manages seat reservations for a computer lab as a schedule-aware desktop and terminal application on one shared core. Students book a seat for a date and a start/end time (or a walk-in "book now" slot), check in when they arrive, and are released automatically when they do not show up. Administrators shape labs and opening hours, run class-time blocks and emergency closures, watch a live usage and no-show report, and keep an audit trail. All state is stored in an SQLite database, reached through repository interfaces so the storage can be swapped for PostgreSQL or a REST backend without touching the business rules. An existing plain-text data file (VERSION 4 or 5) is imported automatically and atomically on first use.

## Project Information

- **Department:** Electrical Engineering
- **Group:** Group 9
- **Course:** CS2010 – Object Oriented Programming
- **Instructor:** Jemal Bedaso

## Group Members

1. Chala Assefa Nigussie
2. Fuad Aliyi Abdurahman
3. Sossina Simachew
4. Ammar Munir Mohammed
5. Amanuel Tilahun Lemecha

## Building and Running

The project builds with Maven (3.9+) and needs a JDK 17 or newer.

```text
mvn -q -DskipTests package      # builds target/labseat-1.0.0.jar (fat jar)
java -jar target/labseat-1.0.0.jar            # desktop window (Swing)
java -cp target/labseat-1.0.0.jar com.group9.labseat.ui.cli.ConsoleApp   # terminal
```

Without Maven, the double-click launchers compile only the main sources:

- **Windows:** double-click `run-desktop.bat`
- **macOS:** double-click `run-desktop.command`
- **Linux:** run `sh run-desktop.sh`

These launchers need only a JDK; when SQLite is not on the classpath they automatically fall back to the plain-text data file, so the program still runs. Tests are built and run by Maven only.

## Data Storage and Migration

- **SQLite (preferred):** the database lives at `data/labseat.db`. The schema evolves through numbered migrations (`PRAGMA user_version`; currently version 4). Writes run inside `BEGIN IMMEDIATE` transactions guarded by database triggers, so two users or two processes can never create overlapping active bookings for the same seat or overlapping slots for the same student — exactly one of the racing writers wins.
- **Legacy import:** when the database is empty and `data/computer-lab-data.txt` exists, it is imported automatically. The whole file is parsed and validated first; bookings of inactive students are reconciled (dropped with a note); every accepted row is written in a single transaction, so a corrupted file leaves zero partial state. The source file is only ever read.
- **Text fallback:** on machines without the SQLite driver the program uses `data/computer-lab-data.txt` (VERSION 5) with the same atomic backup-then-swap save as before.

## Configuration

- **Booking limits** (administrator → *Set booking limits*, or the desktop *Usage report* tab): minimum and maximum slot length, slot step, advance days, maximum upcoming bookings, hours per day, check-in grace, running-late hold, late-cancel cutoff, waitlist claim window, strike window and strike limit. They are stored in the `config` table and survive restarts.
- **Per lab:** time zone (`Africa/Addis_Ababa` by default), opening minutes per day, closed weekdays, and holidays. A closing time earlier than the opening time models an overnight lab.

## Features

### Students
- Register, sign in, and change their own password (policy: 8–128 characters, letters and digits)
- Book a seat for a date, start time and end time, or a walk-in "book now" slot; pick a seat from the map or ask for the first free seat in the window
- See live seat status — with privacy: students see *Reserved / Available / Maintenance*, never other students' names or IDs
- Check in during the grace period, hold a seat once as "running late", check out early to free the remaining time
- Reschedule atomically, extend only into a free following slot, shorten, or cancel — early and late cancellations are recorded differently
- Join the waitlist for a lab and window; a freed window is offered with a claim deadline and in-app notification
- Report a broken seat: it goes to maintenance, the booking is freed, and a free seat is suggested
- Export a booking as an RFC 5545 calendar file (.ics)

### Administrators
- Multiple admin accounts; the last active administrator cannot be deactivated; one-time recovery codes; forced password change after a reset
- Manage labs (add, rename, resize, remove), opening hours, weekends and holidays
- Weekly class/exam blocks and one-off emergency closures: conflicting future bookings are cancelled automatically with zero penalty and the students are notified
- Cancel any booking (state `ADMIN_CANCELLED`, mandatory-free), reset no-show strikes, view the audit log
- Account tools: register students, search by ID or name, deactivate (releases bookings), reactivate, reset passwords
- Usage report (occupancy, busiest lab, account totals), schedule report (booking states, no-show rate, busiest starting hours), safe CSV export with formula-injection escaping
- Login lockout after repeated failures (sliding window, time-based unlock)

### Background scheduler
A daemon thread runs a pass every 30 seconds: it marks no-shows after the check-in deadline (adding strikes), completes ended sessions, and hands waitlist windows to the next student. Tests drive the same pass directly with an injected `Clock`, never with `Thread.sleep`.

## Invariants

- No overlapping active bookings per seat; no overlapping bounded slots per student; back-to-back (end == next start) is allowed
- Walk-in reservations stay open-ended and keep the original behaviour
- Only active, non-paused student accounts can book (booking pauses after repeated no-shows)
- Moves and extensions are atomic; a failure reverts; no-op self-moves are rejected
- A corrupted import leaves zero partial state; at least one active admin always exists
- Blackouts and closures never issue penalties
- Empty states (no labs, seats, users or bookings) render without division by zero

## Running the Tests

```text
mvn test
```

The JUnit 5 suite covers the original 38 behaviour checks plus security (policy, versioned hashes, lockout, multi-admin, recovery codes), the SQLite store (migrations, triggers, atomic import), concurrency races, the scheduling engine (slots, open hours, holidays, check-in, no-shows, strikes, waitlist, blocks, closures, maintenance) and the exports (CSV escaping, ICS, report empty states) — 89 checks in total.

## Project Structure

```text
src/main/java/com/group9/labseat/
    domain and services (User, Lab, Seat, Booking, AccountService,
    ReservationService, ReportService, Bootstrap, Persistence, ...)
    repo/      repository interfaces and records (swap SQLite for anything)
    store/     SqliteStore with schema migrations and overlap triggers
    export/    safe CSV and ICS builders
    ui/cli/    terminal front end (ConsoleApp)
    ui/swing/  desktop front end (LabSeatGui, StudentPanel, AdminPanel, SeatMapPanel)
src/test/java/com/group9/labseat/   JUnit 5 suite
run-desktop.bat / .command / .sh    double-click launchers
pom.xml                             Maven build (JUnit 5, SQLite, shade plugin)
```
