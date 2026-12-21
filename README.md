# Computer Lab Seat Reservation System

## Project Description

This Java console program helps students reserve seats in a computer lab. Students can create accounts, sign in, and manage up to three reservations at a time, each recorded with the date and time it was made. An administrator can shape the labs, manage student accounts, review seat use, and export a usage report.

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

Install JDK 17 or newer. Open a terminal in this folder and run:

```text
javac -d out *.java
java -cp out App
```

The program creates `data/computer-lab-data.txt` the first time it saves information. Before every save the previous data file is copied to `data/computer-lab-data.txt.bak`, so the last working state is kept if a save or an edit goes wrong. Passwords are stored as salted hashes, not as plain text, and every new password must be at least 6 characters long and contain both letters and digits. Passwords are visible while typed in the terminal.

## Run the Tests

The same compile command builds the test suite together with the program. Running `Tests` prints one line per check and exits with a non-zero status if a check fails. The suite covers accounts, reservations, lab management, the data file formats and the printed reports, so a failing feature is caught before it is committed.

```text
java -cp out Tests
```

## How It Works

1. The first start asks for one administrator account, then shows the main menu.
2. Students register from the main menu and log in with their ID and password. Inside the student menu they can view labs, open a seat map, reserve a seat (pressing Enter picks the first free seat), change or cancel a reservation, and change their password.
3. The administrator manages labs (add, rename, resize, remove), student accounts (register, search, deactivate, reactivate, reset password) and any reservation, and can view or export the usage report.
4. Every change is written to `data/computer-lab-data.txt` immediately, so nothing is lost when the program closes.

## Account Status and Data Files

A student account is either active or inactive. An inactive student cannot sign in, and the reservations of a student are cancelled when the administrator deactivates the account. Only an administrator can reactivate it or reset its password. The password is always checked before the account status is reported, so a wrong password never reveals that an account exists or is inactive.

The data file uses version 4, and every booking records the date and time it was reserved. Files saved by earlier versions of the program (versions 3 and 2, and the original single-lab format) are still loaded, and they are saved again in the current format the next time data is written. A file written by this version cannot be read by an older build of the program.

## Project Status

This is a console-based project with local file storage, tested by a dependency-free test suite that ships with the code. Administrators can add multiple labs of 1 to 100 seats each, add or remove the free seats of a lab, rename a lab, or remove a lab that has no reservations. Students can hold up to three reservations, see the seats as a map, let the program suggest a free seat, and cancel straight from their reservation list. Reservations keep the date and time they were made. Administrators can search student accounts, inspect the reservations of one student, deactivate or reactivate accounts, and reset passwords; every user can change their own password. The usage report shows occupancy, the busiest lab and account totals, and can be saved to a text file. Every save backs up the previous data file, and data from older program versions still loads. Existing single-lab data is loaded into a default lab named "Main Lab". A graphical interface is not included.
