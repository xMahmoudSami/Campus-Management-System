# 🎓 Smart University Management System

A full-stack, three-tier desktop application built in **Java** that integrates **JavaFX (GUI)**, **TCP Sockets (Networking)**, **Multithreading & Synchronization**, and **JDBC (Relational Database)** to manage university workflows for **Students**, **Instructors**, and **Administrators**.

## 📋 Table of Contents

1. [Project Overview](#-project-overview)

2. [System Architecture](#-system-architecture)

3. [Design Architecture & Package Structure](#-design-architecture--package-structure)

4. [Database Schema & Integrity Rules](#-database-schema--integrity-rules)

5. [Client–Server Communication Protocol](#-clientserver-communication-protocol)

6. [Multithreading & Synchronization Strategy](#-multithreading--synchronization-strategy)

7. [Core Features by Role](#-core-features-by-role)

8. [Team Division (4 Members)](#-team-division-4-members)

## 🎯 Project Overview

The **Smart University Management System** allows university users to interact through a responsive JavaFX graphical user interface that communicates over TCP sockets with a multithreaded Java application server.

> **Strict Architectural Rule:** The JavaFX client **never** connects directly to the database. All business logic, concurrency control, validation, and JDBC operations are executed exclusively on the server side.

## 🏗️ System Architecture

The application follows a **Three-Tier Client–Server Architecture**:

```
+-----------------------------------------------------------------------+
|                        TIER 1: CLIENT (JavaFX)                        |
|  - Login & Role Routing (Student / Instructor / Admin)                |
|  - Dashboards, Course Catalog, Registration, Grade Entry & Reports    |
|  - Background Tasks (Non-blocking UI) + Socket Client Wrapper        |
+-----------------------------------+-----------------------------------+
                                    |
                           TCP Socket Connection
                   (DataInputStream / DataOutputStream)
                                    |
+-----------------------------------v-----------------------------------+
|                   TIER 2: APPLICATION SERVER (Java)                   |
|  - ServerSocket Listener + ExecutorService Thread Pool                |
|  - ClientHandler (Per-Client Session & Request Dispatcher)            |
|  - Service Layer (Business Rules, Seat Locking & Synchronization)     |
|  - DAO Layer (PreparedStatement & Transaction Management)             |
+-----------------------------------+-----------------------------------+
                                    |
                              JDBC Connection
                                    |
+-----------------------------------v-----------------------------------+
|                  TIER 3: DATABASE (MySQL / Relational)                |
|  - Users, Students, Instructors, Courses, Enrollments, Grades         |
|  - Primary Keys, Foreign Keys, Unique & Capacity Constraints          |
+-----------------------------------------------------------------------+

```

### Request Lifecycle Example (Course Registration)

1. **Student** selects a course in the JavaFX UI and clicks **Register**.

2. A background `Task` sends a `REGISTER_COURSE` request through the TCP `Socket` so the JavaFX Application Thread remains responsive.

3. The **Server** assigns/uses the client's worker thread and invokes the synchronized registration service.

4. The **Service/DAO Layer** starts a JDBC transaction, verifies no duplicate registration exists, checks remaining seats (`enrolled < capacity`), inserts into `Enrollments`, and commits.

5. The **Server** returns a structured `SUCCESS` or `ERROR` response, and the **Client** updates the UI and displays an `Alert`.

## 🧩 Design Architecture & Package Structure

Below is the complete project structure along with the exact contents and assigned role owner for every file:

```
smart-university-management-system/
├── README.md                          # [Owner: Integration, QA & Bonus Developer] Project architecture, protocol specs, DB rules, and team division guide
├── .gitignore                         # [Owner: Integration, QA & Bonus Developer] Excludes compiled binaries (.class, /target, /out) and IDE config files
│
├── database/
│   ├── schema.sql                     # [Owner: Database & JDBC Developer] DDL script creating Users, Students, Instructors, Courses, Enrollments, Grades with PKs, FKs, and constraints
│   └── seed.sql                       # [Owner: Database & JDBC Developer] Initial DML script inserting sample admin, instructors, students, and courses for testing
│
├── shared/
│   └── src/com/university/shared/
│       ├── protocol/
│       │   ├── ActionType.java        # [Owner: Integration, QA & Bonus Developer | Co-op: Networking & Concurrency Developer] Enum defining all supported operations (LOGIN, GET_COURSES, REGISTER_COURSE, UPDATE_GRADE, etc.)
│       │   ├── Request.java           # [Owner: Integration, QA & Bonus Developer | Co-op: Networking & Concurrency Developer] Standardized client-to-server request structure (action, userId/token, payload fields)
│       │   └── Response.java          # [Owner: Integration, QA & Bonus Developer | Co-op: Networking & Concurrency Developer] Standardized server-to-client response structure (status SUCCESS/ERROR, message, data payload)
│       └── model/
│           ├── User.java              # [Owner: Integration, QA & Bonus Developer] Base entity representing user_id, username, fullName, email, and role
│           ├── Student.java           # [Owner: Integration, QA & Bonus Developer] Data model holding student_id, user_id, department, and academicYear
│           ├── Instructor.java        # [Owner: Integration, QA & Bonus Developer] Data model holding instructor_id, user_id, and department
│           ├── Course.java            # [Owner: Integration, QA & Bonus Developer] Data model holding course_id, courseName, description, capacity, enrolledCount, and instructor info
│           ├── Enrollment.java        # [Owner: Integration, QA & Bonus Developer] Data model linking student_id, course_id, enrollmentDate, and status
│           └── Grade.java             # [Owner: Integration, QA & Bonus Developer] Data model holding grade_id, enrollment_id, grade value, and remarks
│
├── server/
│   └── src/com/university/server/
│       ├── ServerMain.java            # [Owner: Networking & Concurrency Developer] Server entry point: initializes DB connection, starts ServerSocket, and manages ExecutorService thread pool
│       ├── network/
│       │   └── ClientHandler.java     # [Owner: Networking & Concurrency Developer] Runnable per client socket; reads DataInputStream requests, routes to services, and writes DataOutputStream responses
│       ├── service/
│       │   ├── AuthService.java       # [Owner: Networking & Concurrency Developer | Co-op: Database & JDBC Developer] Validates login credentials, verifies roles, and manages active user sessions
│       │   ├── CourseService.java     # [Owner: Networking & Concurrency Developer | Co-op: Database & JDBC Developer] Handles course listing, filtering, instructor class lists, and grade entry validation
│       │   ├── EnrollmentService.java # [Owner: Networking & Concurrency Developer | Co-op: Database & JDBC Developer] Synchronized service preventing race conditions on last available seat during registration/drop
│       │   └── AdminService.java      # [Owner: Networking & Concurrency Developer | Co-op: Database & JDBC Developer] Handles admin operations (manage users, create/update/delete courses, assign instructors, generate reports)
│       └── dao/
│           ├── DatabaseConnection.java# [Owner: Database & JDBC Developer] Configures and provides JDBC Connection instances and transaction helper utilities
│           ├── UserDAO.java           # [Owner: Database & JDBC Developer] PreparedStatement CRUD queries for Users, Students, and Instructors tables
│           ├── CourseDAO.java         # [Owner: Database & JDBC Developer] PreparedStatement CRUD queries for Courses, capacity checks, and instructor assignments
│           ├── EnrollmentDAO.java     # [Owner: Database & JDBC Developer] Transactional queries for registering/dropping courses, duplicate checks, and seat counting
│           └── GradeDAO.java          # [Owner: Database & JDBC Developer] Transactional PreparedStatement queries for inserting, updating, and retrieving student grades
│
└── client/
    └── src/com/university/client/
        ├── ClientApp.java             # [Owner: JavaFX GUI Developer] JavaFX Application entry point: initializes primary Stage, loads Login view, and manages scene switching
        ├── network/
        │   └── ServerConnection.java  # [Owner: Networking & Concurrency Developer | Co-op: JavaFX GUI Developer] Client TCP Socket wrapper using DataInputStream/DataOutputStream to send Requests and receive Responses
        ├── controller/
        │   ├── LoginController.java               # [Owner: JavaFX GUI Developer] Validates login inputs, sends LOGIN request via background Task, and routes user by role
        │   ├── StudentDashboardController.java    # [Owner: JavaFX GUI Developer] Handles student profile view/edit, course search/filter, register/drop actions, and grade viewing
        │   ├── InstructorDashboardController.java # [Owner: JavaFX GUI Developer] Handles assigned courses view, enrolled student class lists, and grade submission/updates
        │   └── AdminDashboardController.java      # [Owner: JavaFX GUI Developer] Handles user management, course creation/capacity/instructor assignment, and registration reports
        └── view/
            ├── login.fxml             # [Owner: JavaFX GUI Developer] JavaFX layout for Login screen (TextField, PasswordField, role feedback, Login Button)
            ├── student_dashboard.fxml # [Owner: JavaFX GUI Developer] JavaFX layout for Student tabs (Course Catalog TableView, My Courses, Grades, Profile)
            ├── instructor_dashboard.fxml # [Owner: JavaFX GUI Developer] JavaFX layout for Instructor tabs (Assigned Courses, Class List TableView, Grade Entry form)
            ├── admin_dashboard.fxml   # [Owner: JavaFX GUI Developer] JavaFX layout for Admin tabs (Users CRUD, Courses CRUD, Reports summary)
            └── styles.css             # [Owner: JavaFX GUI Developer] Shared JavaFX stylesheet for consistent colors, tables, buttons, and form spacing

```

## 🗄️ Database Schema & Integrity Rules

The server uses **JDBC** with `PreparedStatement` for all queries. The relational database contains at least the following six tables:

| Table | Fields | Purpose & Constraints | 
| ----- | ----- | ----- | 
| **`Users`** | `user_id` (PK), `username` (UNIQUE), `password_hash`, `full_name`, `email` (UNIQUE), `role` | Authentication & role (`STUDENT`, `INSTRUCTOR`, `ADMIN`) | 
| **`Students`** | `student_id` (PK), `user_id` (FK → `Users`), `department`, `academic_year` | Student-specific academic profile | 
| **`Instructors`** | `instructor_id` (PK), `user_id` (FK → `Users`), `department` | Instructor-specific profile | 
| **`Courses`** | `course_id` (PK), `course_name`, `description`, `schedule`, `capacity`, `instructor_id` (FK → `Instructors`) | Course metadata, schedule, assigned instructor, and seat cap (`capacity > 0`) |
| **`Enrollments`** | `enrollment_id` (PK), `student_id` (FK → `Students`), `course_id` (FK → `Courses`), `enrollment_date`, `status` | Active/dropped enrollments; `UNIQUE(student_id, course_id)` prevents duplicates | 
| **`Grades`** | `grade_id` (PK), `enrollment_id` (FK → `Enrollments`), `grade`, `remarks` | Academic results tied to a student's course enrollment | 

### Mandatory Data Integrity Rules

* **Prepared Statements:** Every SQL statement must use `PreparedStatement` to eliminate SQL injection vulnerabilities.

* **Duplicate Prevention:** Enforced both at the application level and via a composite unique constraint on `(student_id, course_id)` for active enrollments.

* **Capacity Enforcement:** Current enrollment count is verified against `Courses.capacity` before inserting a new record.

* **Transactions:** Multi-step operations (e.g., course enrollment or grade updates) must use `conn.setAutoCommit(false)` with explicit `commit()` and `rollback()` on failure.

## 📡 Client–Server Communication Protocol

Client and server communicate over TCP sockets using `DataInputStream` and `DataOutputStream` exchanging structured UTF-8 messages (e.g., delimited frames or JSON strings).

### Message Structure

* **Request Format:** `ACTION|TOKEN_OR_USER_ID|PAYLOAD`

* **Response Format:** `STATUS|MESSAGE|DATA_PAYLOAD` (`STATUS` is `SUCCESS` or `ERROR`)

### Core Supported Operations

| Operation | Role | Request Payload | Server Action & Response | 
| ----- | ----- | ----- | ----- | 
| `LOGIN` | All | `username`, `password` | Validates credentials; returns user profile & role | 
| `LOGOUT` | All | `user_id` | Closes active session cleanly | 
| `GET_PROFILE` / `UPDATE_PROFILE` | Student | `user_id`, editable fields | Reads or updates permitted profile fields | 
| `GET_COURSES` | All | Optional filter (`keyword`, `dept`) | Returns course list with schedule, instructor & remaining seats |
| `REGISTER_COURSE` | Student | `student_id`, `course_id` | Checks duplicates & capacity atomically; enrolls student | 
| `DROP_COURSE` | Student | `student_id`, `course_id` | Updates/removes enrollment and frees seat | 
| `VIEW_GRADES` | Student | `student_id` | Returns enrolled courses, grades, and remarks | 
| `GET_ASSIGNED_COURSES` | Instructor | `instructor_id` | Returns courses taught by the instructor | 
| `GET_CLASS_LIST` | Instructor | `course_id` | Returns enrolled students for a course | 
| `UPDATE_GRADE` | Instructor | `enrollment_id`, `grade`, `remarks` | Inserts or updates grade record inside a transaction | 
| `MANAGE_USER` | Admin | `ADD/EDIT/DELETE`, user fields | Creates, updates, or deletes student/instructor accounts | 
| `ADD_COURSE` / `UPDATE_COURSE` / `DELETE_COURSE` | Admin | Course fields, `schedule`, `instructor_id`, `capacity` | Manages courses, schedule, capacity, and instructor assignments; capacity cannot be reduced below active enrollment |
| `GET_REPORTS` | Admin | Report type | Returns enrollment counts and course summaries | 

## 🧵 Multithreading & Synchronization Strategy

1. **Concurrent Server Connections:** `ServerMain` accepts incoming TCP connections via `ServerSocket` and delegates each client socket to a bounded `ExecutorService` thread pool (`Executors.newCachedThreadPool()` or `newFixedThreadPool(...)`).

2. **Non-Blocking JavaFX UI:** All socket I/O on the client executes inside `javafx.concurrent.Task` or background threads. UI updates are dispatched back to the UI thread using `Platform.runLater(...)` or `task.setOnSucceeded(...)`.

3. **Race Condition Protection (Last Available Seat):**

   * Course registration locks on a course-level lock object (or `synchronized` critical section in `EnrollmentService`) **combined** with a database transaction (`SELECT ... FOR UPDATE` or transactional count check).

   * This guarantees that if two students click **Register** simultaneously for the last remaining seat, exactly one succeeds and the second receives a clear `Course is full` response.

4. **Disconnect & Error Resilience:** Socket `EOFException` and `IOException` events are caught per `ClientHandler` so an unexpected client disconnect cleans up resources without affecting other connected users.

## 🖥️ Core Features by Role

* **Student:**

  * Login/logout with input validation.

  * View & edit permitted profile details.

  * Browse, search, and filter courses; view instructor, schedule, and available seats.

  * Register for or drop courses with instant confirmation/error alerts.

  * View enrolled courses, grades, and academic results.

* **Instructor:**

  * View assigned courses and enrollment statistics.

  * Inspect class lists of enrolled students.

  * Enter and update student grades and remarks.

* **Administrator:**

  * Create, edit, and delete student and instructor accounts.

  * Create, update, and delete courses; set capacities; assign instructors.

  * View system-wide registration summaries and reports.

## 👥 Team Division (4 Members)

### 1. JavaFX GUI Developer

* Build Login screen with validation and role-based routing (`Student`, `Instructor`, `Admin`).

* Build role-specific Dashboards and all required JavaFX views (`TableView`, `ComboBox`, `TextField`, `PasswordField`, `Alert`, etc.).

* Implement client-side search/filtering and clear success/error feedback dialogs.

* Ensure all network calls run asynchronously off the JavaFX Application Thread.

### 2. Database & JDBC Developer

* Design the relational schema (`Users`, `Students`, `Instructors`, `Courses`, `Enrollments`, `Grades`) with PKs, FKs, and constraints.

* Write `schema.sql` and `seed.sql` for quick environment setup.

* Implement all server-side DAO classes using JDBC and `PreparedStatement`.

* Enforce duplicate enrollment checks, capacity validation, and ACID transactions (`commit` / `rollback`).

### 3. Networking & Concurrency Developer

* Implement TCP `ServerSocket` on the server and `Socket` client wrapper using `DataInputStream` / `DataOutputStream`.

* Build the request dispatcher and response formatter for all operations (`LOGIN`, `GET_COURSES`, `REGISTER_COURSE`, `DROP_COURSE`, `VIEW_GRADES`, `ADD_COURSE`, `UPDATE_GRADE`, etc.).

* Configure `ExecutorService` multithreading to handle concurrent clients.

* Implement synchronization/locking for critical sections (last-seat booking) and graceful error/disconnection handling.

### 4. Integration, QA & Bonus Developer

* Define and maintain the System & Design Architecture, shared `model` classes, and `protocol` contracts across all layers.

* Integrate Client, Server, and Database modules into a single runnable system.

* Write and execute end-to-end tests and multithreaded concurrency tests (simulating simultaneous last-seat registration and abrupt client disconnects).

* Implement optional bonus features (e.g., admin audit log, active connected users monitor, exportable CSV/PDF reports, or grade notifications) and coordinate final documentation & demo.
