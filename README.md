# Computer Lab Seat Reservation System

## Project Description

This Java program manages seat reservations for a computer lab as a schedule-aware desktop and terminal application on one shared core. Students book a seat for a date and a start/end time (or a walk-in "book now" slot), check in when they arrive, and are released automatically when they do not show up. Administrators shape labs and opening hours, run class-time blocks and emergency closures, watch a live usage and no-show report, and keep an audit trail. The project is **100% Java**: it needs only a JDK, carries no native libraries and no runtime dependencies — all state is stored by a small embedded store written entirely in Java SE, reached through repository interfaces so the storage can be swapped for a SQL database or a REST backend without touching the business rules. An existing plain-text data file (VERSION 4 or 5) is imported automatically and atomically on first use.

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
mvn -q -DskipTests package      # builds target/labseat-1.0.0.jar
java -jar target/labseat-1.0.0.jar            # desktop window (Swing)
java -cp target/labseat-1.0.0.jar com.group9.labseat.ui.cli.ConsoleApp   # terminal
```

The jar has no bundled dependencies because the program itself needs none — everything is plain Java SE. Maven is only used to compile, run tests and package the jar.

Without Maven, the double-click launchers compile only the main sources with plain `javac`:

- **Windows:** double-click `run-desktop.bat`
- **macOS:** double-click `run-desktop.command`
- **Linux:** run `sh run-desktop.sh`

These launchers need only a JDK — no downloads of any kind. Tests are built and run by Maven only.

## Data Storage and Migration

- **Embedded store (preferred):** 100% Java, no native code. The data lives in `data/labseat.store` (store format version 4) as a small tab-delimited text file that is rewritten atomically after every change: the previous file is kept as `.bak`, the new content is written to a temporary file and renamed into place, so a crash can never leave a half-written store. Writes are serialized through a `labseat.store.lock` sidecar, and every write re-checks the overlap rules — two instances, two windows or two whole programs on the same data folder can never create overlapping active bookings for the same seat or overlapping bounded slots for the same student; exactly one of the racing writers wins.
- **Legacy import:** when the store is empty and `data/computer-lab-data.txt` exists, it is imported automatically. The whole file is parsed and validated first; bookings of inactive students are reconciled (dropped with a note); every accepted row is written in a single atomic step, so a corrupted file leaves zero partial state. The source file is only ever read. If you previously ran the experimental native-driver version, the old `data/labseat.db` file can no longer be opened (it needs the SQLite C library); export your data or delete that file and the program will fall back to the text file or start fresh.
- **Text fallback:** when the embedded store cannot be opened (for example a read-only folder), the program uses `data/computer-lab-data.txt` (VERSION 5) with the same atomic backup-then-swap save as before.

## Configuration

- **Booking limits** (administrator → *Set booking limits*, or the desktop *Usage report* tab): minimum and maximum slot length, slot step, advance days, maximum upcoming bookings, hours per day, check-in grace, running-late hold, late-cancel cutoff, waitlist claim window, strike window and strike limit. They are stored in the store's configuration section and survive restarts.
- **Per lab:** time zone (`Africa/Addis_Ababa` by default), opening minutes per day, closed weekdays, and holidays. A closing time earlier than the opening time models an overnight lab.

## Features

### Students
- Register, sign in, and change their own password (policy: 8–128 characters, letters and digits)
- Book a seat for a day of the week, a start time and an end time, or a walk-in "book now" slot; pick a seat from the map or ask for the first free seat in the window. Days are chosen Monday-to-Sunday: the desktop app shows a day dropdown with the exact date it stands for (e.g. Monday = Mon, Mar 2, marked "today" when it is), the reschedule dialog shows the same hint, and the terminal accepts either a weekday name or a YYYY-MM-DD date. A picked day always books the next occurrence of that weekday, today included. Times are shown and chosen as friendly AM/PM values (9:00 AM, 2:30 PM) everywhere in the desktop and terminal apps; typing 24-hour times (19:30) also works in the terminal and reschedule dialogs. Weekday names also appear in booking lists and receipts, the CSV export carries a weekday column, calendar (.ics) invitations name the weekday, and the schedule report breaks bookings down by weekday
- See live seat status — with privacy: students see *Reserved / Available / Maintenance*, never other students' names or IDs
- Check in during the grace period, hold a seat once as "running late", check out early to free the remaining time
- Reschedule atomically, extend only into a free following slot, shorten, or cancel — early and late cancellations are recorded differently
- Join the waitlist for a lab and window; a freed window is offered with a claim deadline and in-app notification, and the student claims it from the terminal menu (*Claim a waitlist offer*) which shows the window and the minutes left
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

- No overlapping active bookings per seat; no overlapping bookings per student — bounded slots may not overlap each other, and a reservation that runs until cancelled covers every later moment so it cannot be combined with timed bookings in either direction; several holds together stay allowed, and back-to-back (end == next start) is allowed
- Walk-in reservations stay open-ended and keep the original behaviour
- The six-hours-per-day limit counts every kind of booking: timed bookings, walk-ins with a duration, claimed waitlist offers, and the new window of a reschedule or extension
- Only active, non-paused student accounts can book (booking pauses after repeated no-shows)
- Moves and extensions are atomic; a failure reverts; no-op self-moves are rejected
- A corrupted import leaves zero partial state; at least one active admin always exists
- Blackouts and closures never issue penalties
- Empty states (no labs, seats, users or bookings) render without division by zero

## Running the Tests

```text
mvn test
```

The JUnit 5 suite covers the original 38 behaviour checks plus security (policy, versioned hashes, lockout, multi-admin, recovery codes), the embedded store (round trips, overlap rules, two-instance races, atomic import), concurrency races, the scheduling engine (slots, open hours, holidays, check-in, no-shows, strikes, waitlist, blocks, closures, maintenance), the weekday day picker and its resolver, the per-student overlap and daily-hour limits, and the exports (CSV escaping, ICS, report empty states) — 123 checks in total.

## Project Structure

```text
src/main/java/com/group9/labseat/
    domain and services (User, Lab, Seat, Booking, AccountService,
    ReservationService, ReportService, Bootstrap, Persistence, ...)
    repo/      repository interfaces and records (swap the store for anything)
    store/     EmbeddedStore - a 100% Java store with atomic writes and overlap rules
    export/    safe CSV and ICS builders
    ui/cli/    terminal front end (ConsoleApp)
    ui/swing/  desktop front end (LabSeatGui, StudentPanel, AdminPanel, SeatMapPanel)
src/test/java/com/group9/labseat/   JUnit 5 suite
run-desktop.bat / .command / .sh    double-click launchers
pom.xml                             Maven build (JUnit 5 for tests; no runtime dependencies)
```
