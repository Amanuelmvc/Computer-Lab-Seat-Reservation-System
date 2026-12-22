# Computer Lab Seat Reservation System

## Project Description

This Java program helps students reserve seats in a computer lab. It opens as a desktop window (Swing) or, with the same commands, runs in the terminal — both front ends use the same accounts, business logic, and data file. Students can create accounts, sign in, and manage up to three reservations at a time, each recorded with the date and time it was made. An administrator can shape the labs, manage student accounts, review seat use, and export a usage report.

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

## Features

- Create the first administrator account when the program starts for the first time
- Run as a desktop window with a login screen, clickable seat map, forms, and tabs (LabSeatGui), or as the original terminal program (App) — both share one data file
- Register and sign in as a student
- View labs and their seats, reserve up to three seats at a time, change a reservation, or cancel one
- Match account IDs regardless of letter case when reserving, changing, or cancelling seats
- Say exactly why a seat cannot be reserved, such as the seat being taken or the reservation limit being reached
- Suggest the first free seat when a student reserves without typing a seat number
- Show the seats of a lab as a compact map with reserved seats and their owners listed
- Let administrators add labs with 1 to 100 seats each, add seats to a lab, or remove the free seats at its end
- Let administrators rename a lab or remove a lab that has no reservations
- Let administrators register students, list accounts, and cancel any reservation
- Let administrators deactivate a student account, reactivate it, or reset its password
- Let administrators search student accounts by ID or name fragment
- Let administrators view every reservation of one student, with the seat and the time
- Let students and administrators change their own password
- Show each student their own reservations, with the time of every reservation
- Let students cancel a reservation straight from their reservation list
- View a usage report for each lab and for all labs together, with occupancy percentages, the busiest lab, and account totals
- Let administrators save the usage report to a text file
- Save accounts and reservations in a local data file so they are still there after closing

## Run the Program

The easiest way after downloading the project (Code → Download ZIP) and extracting it:

- **Windows:** double-click `run-desktop.bat`
- **macOS:** double-click `run-desktop.command` (in Terminal: `sh run-desktop.command`)
- **Linux:** run `sh run-desktop.sh`

The launcher compiles the program and opens the desktop window. It needs a JDK (version 17 or newer, for example from [adoptium.net](https://adoptium.net)); if Java is missing it says so instead of failing silently.

With Maven installed, the same steps are:

```text
mvn -q -DskipTests package
java -jar target/labseat-1.0.0.jar
```

To run the terminal version instead, use `java -cp build/classes com.group9.labseat.ui.cli.ConsoleApp` after the launcher compiled it (or `mvn -q -DskipTests package` first).

The desktop window opens with a login screen. Students pick a lab and click a seat in the seat map to reserve it, cancel it, or move one of their reservations there; the administrator gets tabs for labs, student accounts, reservations, and the usage report. To use the terminal version instead, run `java -cp out App`.

The program creates `data/computer-lab-data.txt` the first time it saves information. Before every save the previous data file is copied to `data/computer-lab-data.txt.bak`, so the last working state is kept if a save or an edit goes wrong. Passwords are stored as salted hashes, not as plain text, and every new password must be at least 6 characters long and contain both letters and digits. Passwords are visible while typed in the terminal.

## Run the Tests

The project uses JUnit 5 and Maven. The suite covers accounts, reservations, lab management, the data file formats and the printed reports, so a failing feature is caught before it is committed.

```text
mvn test
```

## How It Works

1. The first start asks for one administrator account, then shows the login screen of the desktop window.
2. Students register in the login window and sign in. In the student window they pick a lab, click a free seat in the map to reserve it (or ask for the first free seat), cancel or move a reservation, and change their password.
3. The administrator works through tabs: labs (add, rename, resize, remove, inspect the seat map), student accounts (register, search, deactivate, reactivate, reset password), reservations (cancel any seat), and the usage report (view or save to a file).
4. Every change is written to `data/computer-lab-data.txt` immediately, so nothing is lost when the program closes.

## Account Status and Data Files

A student account is either active or inactive. An inactive student cannot sign in, and the reservations of a student are cancelled when the administrator deactivates the account. Only an administrator can reactivate it or reset its password. The password is always checked before the account status is reported, so a wrong password never reveals that an account exists or is inactive.

The data file uses version 4, and every booking records the date and time it was reserved. Files saved by earlier versions of the program (versions 3 and 2, and the original single-lab format) are still loaded, and they are saved again in the current format the next time data is written. A file written by this version cannot be read by an older build of the program.

## Project Status

This project has a desktop window (Swing) and a terminal front end on top of one shared service layer, with local file storage and a dependency-free test suite that ships with the code. Administrators can add multiple labs of 1 to 100 seats each, add or remove the free seats of a lab, rename a lab, or remove a lab that has no reservations. Students can hold up to three reservations, see the seats as a clickable map, let the program suggest a free seat, and cancel straight from their reservation list. Reservations keep the date and time they were made. Administrators can search student accounts, inspect the reservations of one student, deactivate or reactivate accounts, and reset passwords; every user can change their own password. The usage report shows occupancy, the busiest lab and account totals, and can be saved to a text file. Every save backs up the previous data file, and data from older program versions still loads. Existing single-lab data is loaded into a default lab named "Main Lab".
