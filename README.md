# Computer Lab Seat Reservation System

## Project Description

This Java console program helps students reserve seats in a computer lab. Students can create accounts, sign in, and manage their reservations. An administrator can manage student accounts, review seat use, and prepare a simple usage report.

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
- View labs and their seats, reserve a free seat, change a reservation, or cancel one
- Let administrators add labs with 1 to 100 seats each
- Let administrators register students, list accounts, and cancel any reservation
- View a usage report for each lab and for all labs together
- Save accounts and reservations in a local data file so they are still there after closing

## Run the Program

Install JDK 17 or newer. Open a terminal in this folder and run:

```text
javac -d out Admin.java AccountService.java App.java DataStore.java Lab.java PasswordHasher.java ReservationService.java Seat.java Student.java User.java
java -cp out App
```

The program creates `data/computer-lab-data.txt` the first time it saves information. Passwords are stored as salted hashes, not as plain text. Passwords are visible while typed in the terminal.

## Project Status

This is a console-based project with local file storage. Administrators can add multiple labs and choose a seat count from 1 to 100 for each lab. Existing single-lab data is loaded into a default lab named "Main Lab". A graphical interface is not included.
