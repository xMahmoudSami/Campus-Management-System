# Smart University Management System

A full-stack, three-tier desktop application built in **Java** integrating **JavaFX (GUI)**, **TLS-encrypted TCP Sockets (Networking)**, **Multithreading & Synchronization**, and **JDBC with MySQL (Relational Database)** for **Students**, **Instructors**, and **Administrators**.

---

## 1. Project Overview and Objectives

The **Smart University Management System** provides a desktop interface for university course management, registration, grading, and administration.

- **Strict Three-Tier Separation:** The JavaFX client **never** connects directly to MySQL. All authentication, validation, concurrency control, business rules, and JDBC operations run exclusively on the server.
- **Encrypted Transport:** All client–server traffic runs over **TLS 1.3 / TLS 1.2** (`SSLServerSocket` / `SSLSocket`) using length-prefixed UTF-8 JSON framing.
- **Concurrency Safety:** Course registration protects the final available seat using per-course synchronization (`EnrollmentService`) combined with database row locking (`SELECT ... FOR UPDATE`) and ACID transactions.

---

## 2. Main Features and Supported User Roles

### Student
- Sign in and sign out with input validation and self-service password change.
- View and update permitted profile details (`full_name`, `email`, `department`, `academic_year`).
- Browse, search (by keyword), and filter (by department, instructor, and seat availability) available courses, including description, schedule, instructor, and remaining seats.
- Register for or drop courses with duplicate-enrollment and capacity enforcement.
- View enrolled courses, grades, and instructor remarks.
- Generate, filter, and export personal academic & enrollment reports to branded **PDF** or **CSV**.
- Private **In-App Chat** with instructors teaching the student's active courses.
- **Notifications** for published grades, course updates, and incoming chat messages.

### Instructor
- View assigned courses and filter enrolled students per course by keyword, department, or grade status.
- Assign and update student grades (via dropdown or 1–5 character input) and remarks independently per `(course, student)` enrollment.
- Generate, filter, and export assigned-course and class-roster reports to **PDF** or **CSV**.
- Private **In-App Chat** with students enrolled in the instructor's assigned courses.
- **Notifications** for course assignments and incoming chat messages.

### Administrator
- Create, edit, and delete `STUDENT` and `INSTRUCTOR` accounts, and monitor **Currently Connected Users** with live session counts.
- Create, edit, and delete courses; set capacities (cannot be lowered below active enrollments); set schedules; and assign instructors.
- Generate, filter, and export university-wide enrollment, user directory, and course catalog reports to **PDF** or **CSV**.
- View the append-only chronological **Audit Log** timeline across all administrators with keyword, admin, action, entity, and date-range filters.
- **Notifications** feed (chat remains restricted to Student–Instructor participants).

---

## 3. Technology Stack

- **Language:** Java (compiled targeting **Java 17** via `<maven.compiler.release>17</maven.compiler.release>`; verified on **JDK 25.0.2**)
- **Build System:** Apache Maven (**3.9.16**, multi-module reactor)
- **GUI:** JavaFX **21.0.6** (`javafx-controls`, `javafx-fxml`) + FXML + CSS + inline SVG icons (`UiIcons`)
- **PDF & CSV Export:** `com.github.librepdf:openpdf:1.3.30` (multi-page branded PDF with Unicode/Arabic support) + UTF-8 BOM RFC 4180 CSV
- **Networking & Security:** Java Standard `javax.net.ssl` (**TLSv1.3 / TLSv1.2**), TCP `SSLServerSocket` / `SSLSocket`, `DataInputStream` / `DataOutputStream`
- **Password Hashing:** `org.mindrot:jbcrypt:0.4` (**BCrypt**, cost factor **12**) + legacy `{PBKDF2}` verification
- **Database:** MySQL **8.0+** with `com.mysql:mysql-connector-j:8.4.0` (JDBC `PreparedStatement` + transactions)
- **Testing:** JUnit Jupiter **5.11.4** (`maven-surefire-plugin:3.5.2`)

---

## 4. System Architecture

```text
+-----------------------------------------------------------------------+
|                        TIER 1: CLIENT (JavaFX)                        |
|  - Login & Role Routing (STUDENT / INSTRUCTOR / ADMIN)                |
|  - Dashboards, Course Catalog, Registration, Grade Entry & Reports    |
|  - Background javafx.concurrent.Task + ServerConnection (SSLSocket)   |
+-----------------------------------+-----------------------------------+
                                    |
                         TLS 1.3 / 1.2 over TCP
               (4-byte length-prefixed UTF-8 JSON frames)
                                    |
+-----------------------------------v-----------------------------------+
|                   TIER 2: APPLICATION SERVER (Java)                   |
|  - ServerMain (SSLServerSocket + ThreadPoolExecutor 4..32, queue 256) |
|  - ClientHandler (Session Token Validation, Role Checks, Dispatcher)  |
|  - Service Layer (AuthService, CourseService, EnrollmentService,      |
|                   AdminService, CourseCapacityPolicy)                 |
|  - DAO Layer (DatabaseConnection, UserDAO, CourseDAO,                 |
|               EnrollmentDAO, GradeDAO, PasswordHasher)                |
+-----------------------------------+-----------------------------------+
                                    |
                             JDBC (Server-Only)
                                    |
+-----------------------------------v-----------------------------------+
|                  TIER 3: DATABASE (MySQL 8.0+ / JDBC)                 |
|  - Users, Students, Instructors, Courses, Enrollments, Grades         |
|  - PKs, FKs, UNIQUE(student_id, course_id), CHECK(capacity > 0)       |
+-----------------------------------------------------------------------+
```

---

## 5. Maven Multi-Module Project Structure

```text
Campus-Management-System/
├── pom.xml                                  # Root aggregator POM (Java 17, JavaFX 21.0.6, pluginManagement)
├── .gitignore                               # Ignores target/, application.properties, certs/, *.p12, *.cer, *.log
├── application.properties.example           # Non-secret unified DB & TLS configuration template
├── run.ps1                                  # Unified launcher (Docker uni-db + build + TLS server + JavaFX client)
├── stop.ps1                                 # Stops only the managed ServerMain process (leaves MySQL running)
│
├── database/
│   ├── schema.sql                           # DDL: creates university_db and all 10 tables with PKs, FKs, indexes
│   ├── seed.sql                             # Sample DML (10 users with placeholder hashes, courses, enrollments, grades)
│   ├── migration_add_course_schedule.sql    # Additive migration adding Courses.schedule VARCHAR(255) NULL
│   ├── migration_add_audit_logs.sql         # Additive migration creating AuditLogs table
│   └── migration_add_chat_and_notifications.sql # Additive migration creating Conversations, Messages, Notifications
│
├── shared/
│   ├── pom.xml
│   └── src/com/university/shared/
│       ├── model/
│       │   ├── User.java, Student.java, Instructor.java
│       │   └── Course.java, Enrollment.java, Grade.java
│       └── protocol/
│           ├── ActionType.java              # Enum of all 27 supported protocol operations
│           ├── Request.java                 # Client request record (action, userId, token, payload)
│           ├── Response.java                # Server response record (success, message, data)
│           ├── ProtocolIO.java              # 4-byte length-prefixed UTF-8 framing (max 16 MiB)
│           ├── ProtocolCodec.java           # JSON encoder/decoder for Request and Response
│           └── TlsConfig.java               # Fail-closed JSSE TLS 1.3/1.2 server & client socket factory
│
├── server/
│   ├── pom.xml
│   ├── src/com/university/server/
│   │   ├── ServerMain.java                  # Server entry point (DB check, ThreadPoolExecutor, SSLServerSocket)
│   │   ├── network/ClientHandler.java       # Per-client Runnable dispatcher, auth & role enforcement
│   │   ├── service/
│   │   │   ├── AuthService.java             # ConcurrentHashMap token sessions + live connected users tracking
│   │   │   ├── CourseService.java           # Course queries, class lists, grade validation
│   │   │   ├── EnrollmentService.java       # Per-course lock synchronization for register/drop
│   │   │   ├── AdminService.java            # Admin user, course, report, and audit log orchestration
│   │   │   ├── ReportService.java           # Role-scoped report builder sorted by ID
│   │   │   ├── ChatService.java             # Student-instructor private messaging facade
│   │   │   ├── NotificationService.java     # User-scoped notifications facade
│   │   │   └── CourseCapacityPolicy.java    # Ensures capacity >= 1 and capacity >= active enrollments
│   │   └── dao/
│   │       ├── DatabaseConnection.java      # JDBC connection factory (env vars -> application.properties -> defaults)
│   │       ├── PasswordHasher.java          # Centralized BCrypt (cost 12) + legacy {PBKDF2} verifier
│   │       ├── UserDAO.java                 # Auth, profile, password update, and audited admin user CRUD
│   │       ├── CourseDAO.java               # Course CRUD, audit logging, and course-update notifications
│   │       ├── EnrollmentDAO.java           # Transactional register/drop with FOR UPDATE capacity checks
│   │       ├── GradeDAO.java                # Transactional grade upsert + GRADE_PUBLISHED notifications
│   │       ├── AuditDAO.java                # Append-only administrative audit log persistence & queries
│   │       ├── ChatDAO.java                 # Academic-relationship-enforced conversations & messages
│   │       └── NotificationDAO.java         # Transactional notification creation, querying, and read state
│   └── test/com/university/server/          # 30 JUnit 5 tests (Auth, TLS, Audit, Reports, Chat, Notifications)
│
└── client/
    ├── pom.xml
    ├── src/
    │   ├── com/university/client/
    │   │   ├── ClientApp.java               # JavaFX Application entry point & role-based workspace builder
    │   │   ├── UiIcons.java                 # Lightweight inline SVG icon factory
    │   │   ├── model/
    │   │   │   ├── TableFilter.java         # Client-side multi-criteria table filtering helpers
    │   │   │   └── ReportExporter.java      # Branded multi-page PDF (OpenPDF) & UTF-8 BOM CSV exporter
    │   │   ├── network/ServerConnection.java# Thread-safe SSLSocket client wrapper
    │   │   └── controller/
    │   │       ├── LoginController.java
    │   │       ├── StudentDashboardController.java
    │   │       ├── InstructorDashboardController.java
    │   │       └── AdminDashboardController.java
    │   └── main/resources/com/university/client/view/
    │       ├── login.fxml, student_dashboard.fxml, instructor_dashboard.fxml, admin_dashboard.fxml
    │       └── styles.css
    └── test/com/university/client/          # 7 JUnit 5 tests (ReportExporterTest, TableFilterTest)
```

---

## 6. Prerequisites and Required Software

- **JDK 17 or newer** (tested with JDK 25.0.2; `java` and `keytool` available on `PATH` or via `JAVA_HOME`).
- **Apache Maven 3.9+** (`mvn.cmd` on `PATH` or installed via Maven Wrapper in `~/.m2/wrapper/dists`).
- **MySQL 8.0+** (either a standard local MySQL Server installation **or** Docker Desktop with a MySQL 8.0 container).
- **PowerShell** (Windows PowerShell 5.1+ for `run.ps1` and `stop.ps1`).

---

## 7. Database Setup and Configuration

The server connects to MySQL using `DatabaseConnection.java` with the following configuration precedence:

1. **Environment variables:** `UNIVERSITY_DB_URL`, `UNIVERSITY_DB_USER`, `UNIVERSITY_DB_PASSWORD`
2. **Configuration file:** `application.properties` in the project root (or `server/application.properties`), ignored by Git
3. **Defaults (non-secret):** URL `jdbc:mysql://localhost:3306/university_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`, user `root`, empty password

### Option A — Standard MySQL Server Installation (Recommended General Setup)

1. Install **MySQL Server 8.0+** on Windows, macOS, or Linux and ensure the MySQL service is listening on port `3306` (or your chosen port).
   - *Optional:* You may use **MySQL Workbench** to inspect tables or execute SQL scripts, but MySQL Workbench is **not required** at runtime.
2. Execute the schema and seed scripts using the `mysql` CLI (or MySQL Workbench):
   ```powershell
   mysql -u root -p < database\schema.sql
   mysql -u root -p university_db < database\seed.sql
   ```
   *(If upgrading an existing `university_db` created before the bonus features, apply `database\migration_add_course_schedule.sql`, `database\migration_add_audit_logs.sql`, and `database\migration_add_chat_and_notifications.sql` instead of recreating the database.)*
3. Copy `application.properties.example` to `application.properties` and set your own local MySQL credentials:
   ```powershell
   Copy-Item .\application.properties.example .\application.properties
   ```
   Edit `application.properties`:
   ```properties
   db.url=jdbc:mysql://localhost:3306/university_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
   db.user=root
   db.password=YOUR_LOCAL_MYSQL_PASSWORD
   ```

### Option B — Docker-Based MySQL Installation (Optional Alternative)

1. Create and start a MySQL 8.0 container exposing port `3306` (for example, naming it `uni-db` if you want to use `run.ps1`):
   ```powershell
   docker run -d --name uni-db -e MYSQL_ROOT_PASSWORD=YOUR_LOCAL_MYSQL_PASSWORD -e MYSQL_DATABASE=university_db -p 3306:3306 mysql:8.0
   ```
2. Import the schema and seed data once:
   ```powershell
   Get-Content .\database\schema.sql -Raw | docker exec -i uni-db mysql -uroot -pYOUR_LOCAL_MYSQL_PASSWORD
   Get-Content .\database\seed.sql -Raw | docker exec -i uni-db mysql -uroot -pYOUR_LOCAL_MYSQL_PASSWORD university_db
   ```
3. Configure `application.properties` from `application.properties.example` as shown in Option A.

### Passwords for Seeded Accounts & Self-Service Password Change

`database/seed.sql` inserts 10 sample accounts (`admin1`–`admin2`, `instructor1`–`instructor3`, `student1`–`student5`) with placeholder `password_hash` values (`$2a$10$examplehashplaceholder...`) that **cannot** authenticate until updated with valid BCrypt hashes. Once signed in, any user (`STUDENT`, `INSTRUCTOR`, or `ADMIN`) can update their own password from the **Change password** option in the bottom-left sidebar.

---

## 8. Authentication and Password Hashing Architecture

All password hashing and verification is centralized in `com.university.server.dao.PasswordHasher`:

- **Hashing Algorithm:** **BCrypt** (`org.mindrot.jbcrypt.BCrypt`, cost factor **12**, random salt per password).
- **Length Policy:**
  - Passwords must be **1 to 72 UTF-8 bytes** (`PasswordHasher.validateForHashing`). Passwords exceeding 72 UTF-8 bytes are rejected with a clear error rather than silently truncated.
  - Admin account creation (`UserDAO.manage("ADD", ...)`) additionally requires at least **8 characters**.
  - Passwords are **never trimmed** (`rawStr` in `ClientHandler` and `UserDAO`), preserving leading, trailing, internal spaces, and non-ASCII UTF-8 characters.
- **Verification:** `PasswordHasher.verify(password, encoded)` validates BCrypt (`$2a$`, `$2b$`, `$2y$`) hashes and preserves legacy `{PBKDF2}` verification compatibility. Null, empty, oversized (> 72 UTF-8 bytes), or malformed hashes safely return `false` without crashing `ClientHandler`.
- **Single Source of Truth:** Account creation (`UserDAO`), login (`AuthService` / `UserDAO`), and self-service password changes (`AuthService.changePassword` / `UserDAO.updatePassword`) all use `PasswordHasher`.

---

## 9. TLS Security and Certificate Configuration

All client–server TCP communication is secured with **JSSE TLS** (`TlsConfig.java`):

- **Protocols:** `TLSv1.3` and `TLSv1.2` only.
- **Fail-Closed Design:** Missing, unreadable, or invalid keystores/truststores fail immediately with `IOException`. There is **no** plaintext fallback and **no** trust-all `TrustManager`.
- **Server Identity Verification:** `ServerConnection` enables `HTTPS` endpoint identification (`params.setEndpointIdentificationAlgorithm("HTTPS")`), verifying the server certificate against `SAN` (`dns:localhost`, `ip:127.0.0.1`) during `startHandshake()`.
- **Key Separation:**
  - **Server-side only:** `certs/server-keystore.p12` (contains private key + certificate). Never package or distribute to clients.
  - **Client-side:** `certs/client-truststore.p12` (contains only the exported public certificate). `client-1.0-SNAPSHOT.jar` contains no keystores, certificates, or secrets.

### Generate Local Development Certificates (`keytool`)

```powershell
New-Item -ItemType Directory -Force -Path .\certs | Out-Null
keytool -genkeypair -alias campus-server -keyalg RSA -keysize 2048 -validity 365 -storetype PKCS12 -keystore .\certs\server-keystore.p12 -dname "CN=localhost, OU=Campus, O=University, L=City, ST=State, C=US" -ext "SAN=dns:localhost,ip:127.0.0.1"
keytool -exportcert -alias campus-server -keystore .\certs\server-keystore.p12 -rfc -file .\certs\campus-server.cer
keytool -importcert -noprompt -alias campus-server -file .\certs\campus-server.cer -storetype PKCS12 -keystore .\certs\client-truststore.p12
```

Set `tls.keystore.password` and `tls.truststore.password` in `application.properties` (gitignored). Alternatively, set environment variables `UNIVERSITY_TLS_KEYSTORE`, `UNIVERSITY_TLS_KEYSTORE_PASSWORD`, `UNIVERSITY_TLS_KEY_PASSWORD` (optional), `UNIVERSITY_TLS_TRUSTSTORE`, and `UNIVERSITY_TLS_TRUSTSTORE_PASSWORD`. Keep `certs/server-keystore.p12` on the server only and distribute only `certs/client-truststore.p12` to clients.

### Certificate Renewal and Host Changes

The generated certificate is valid for **365 days**. Before expiration—or when deploying to a different hostname or IP—regenerate `server-keystore.p12` with the updated `-ext "SAN=dns:<hostname>,ip:<ip>"`, re-export `campus-server.cer`, and re-import it into `client-truststore.p12` for all clients.

---

## 10. TCP Client–Server Communication Protocol

- **Transport & Framing:** `ProtocolIO` writes/reads a 4-byte integer length prefix followed by UTF-8 bytes (maximum frame size: **16 MiB**) over `SSLSocket` streams (`DataInputStream` / `DataOutputStream`).
- **Serialization:** `ProtocolCodec` encodes/decodes JSON `Request(action, userId, token, payload)` and `Response(success, message, data)` records.
- **Default Port:** `5050` (configurable via `UNIVERSITY_PORT`; client target host configurable via `UNIVERSITY_HOST`, default `localhost`).

| `ActionType` | Role | Purpose |
|---|---|---|
| `LOGIN` | All | Authenticates credentials; returns session `token` and `user` profile |
| `LOGOUT` | All | Invalidates the active session token |
| `CHANGE_PASSWORD` | All (authenticated) | Updates the signed-in user's `password_hash` after verifying session identity |
| `GET_PROFILE` / `UPDATE_PROFILE` | `STUDENT` | Reads or updates student profile (`fullName`, `email`, `department`, `academicYear`) |
| `GET_COURSES` | All (authenticated) | Lists courses with optional `keyword` and `dept` filters |
| `REGISTER_COURSE` / `DROP_COURSE` | `STUDENT` | Atomically registers or drops a course under per-course lock + DB transaction |
| `VIEW_GRADES` | `STUDENT` | Returns active enrollments, instructor names, grades, and remarks |
| `GET_ASSIGNED_COURSES` | `INSTRUCTOR` | Lists courses assigned to the logged-in instructor |
| `GET_CLASS_LIST` | `INSTRUCTOR` | Lists active enrolled students for an assigned course |
| `UPDATE_GRADE` | `INSTRUCTOR` | Inserts/updates grade and remarks inside a transaction |
| `MANAGE_USER` | `ADMIN` | Operations `LIST_USERS`, `INSTRUCTORS`, `ADD`, `EDIT`, `DELETE` |
| `ADD_COURSE` / `UPDATE_COURSE` / `DELETE_COURSE` | `ADMIN` | Creates, updates (with capacity policy check + notifications), or deletes courses |
| `GET_REPORTS` | `ADMIN` | Returns student count, active enrollment count, and per-course seat summary |
| `GET_ROLE_REPORT` | All (role-scoped) | Builds role-scoped report payload sorted by ID for preview and PDF/CSV export |
| `GET_CONNECTED_USERS` | `ADMIN` | Lists currently connected users with session counts and timestamps |
| `GET_AUDIT_LOGS` | `ADMIN` | Queries paginated, filtered append-only administrative audit events |
| `GET_CHAT_CONVERSATIONS` / `GET_CHAT_MESSAGES` / `SEND_CHAT_MESSAGE` | `STUDENT`, `INSTRUCTOR` | Course-relationship-enforced private messaging and read-state updates |
| `GET_NOTIFICATIONS` / `GET_UNREAD_COUNTS` / `MARK_NOTIFICATION_READ` / `MARK_ALL_NOTIFICATIONS_READ` | All (self-scoped) | Lists user notifications, polls unread counts, and marks items read |

---

## 11. Project Execution and Startup

### Workflow A — Unified Launcher (`run.ps1`, Docker `uni-db`)

After configuring `application.properties` and `certs/`:

```powershell
.\run.ps1
```

`run.ps1` validates Java, Maven, Docker (`uni-db`), and `application.properties`, runs `mvn -o install -DskipTests`, starts `ServerMain` on port `5050` (if not already running under its PID marker), waits until port `5050` accepts connections, and launches the JavaFX client.

To open a **second simultaneous client** against the same running server, run `.\run.ps1` again.

### Workflow B — Direct Maven Execution (Standard MySQL Server or Docker)

1. Build and install all modules:
   ```powershell
   mvn -o clean install
   ```
2. Start the TLS server in Terminal 1 (from project root so `application.properties` is resolved):
   ```powershell
   mvn -o -pl server exec:java
   ```
3. Start one or more JavaFX clients in additional terminals:
   ```powershell
   mvn -o -pl client javafx:run
   ```

---

## 12. Server Shutdown

If started via `.\run.ps1`, stop the managed server cleanly with:

```powershell
.\stop.ps1
```

`stop.ps1` verifies the server PID and start timestamp in `%TEMP%\CampusManagementSystem\server.json` before stopping **only** the managed server process. It never kills unrelated Java processes and leaves MySQL (`uni-db` or local MySQL Server) running with all data intact.

If started manually with `mvn -o -pl server exec:java`, press `Ctrl+C` in the server terminal.

---

## 13. Testing and Build Commands

Run the full Maven reactor build, compiler checks, and all JUnit 5 tests:

```powershell
mvn -o clean install -Dmaven.compiler.showWarnings=true -Dmaven.compiler.compilerArgument=-Xlint:all
```

Run tests only:

```powershell
mvn -o test
```

Current test suites (**37 tests total**):
- **`server/test` (30 tests)**:
  - `PasswordHasherTest` (8 tests): BCrypt hashing/verification, salted uniqueness, space/non-ASCII preservation, 72-byte UTF-8 boundary, malformed/truncated hashes, legacy `{PBKDF2}` compatibility, `UserDAO` role validation.
  - `PasswordChangeTest` (3 tests): authenticated self-service password change across all 3 roles and session identity enforcement over TLS.
  - `TlsTransportTest` (2 tests): TLS 1.3/1.2 encrypted frame exchange, simultaneous dual clients, untrusted certificate rejection (`SSLHandshakeException`), fail-closed missing keystore/truststore checks.
  - `CourseCapacityPolicyTest` (4 tests): capacity validation and concurrent 2-thread last-seat registration lock.
  - `ReportServiceTest` (5 tests): role-scoped report payloads, cross-role rejection, empty datasets, and no secret leakage.
  - `ConnectedUsersTest` (3 tests): login/logout lifecycle, socket-drop pruning, multi-session counting, and thread safety.
  - `AuditLogTest` (3 tests): metadata secret stripping, append-only DAO enforcement, and admin-only TLS authorization.
  - `ChatAndNotificationTest` (2 tests): message validation, active-course chat authorization, admin exclusion, and notification ownership over TLS.
- **`client/test` (7 tests)**:
  - `ReportExporterTest` (3 tests): multi-page branded PDF generation with Arabic/Unicode, UTF-8 BOM CSV escaping, and empty-payload rejection.
  - `TableFilterTest` (4 tests): keyword, exact/unassigned, seat availability, and grade-status filtering.

---

## 14. Troubleshooting Common Problems

- **`Missing required TLS setting 'tls.keystore'` / `TLS server keystore file not found`**: Generate certificates with `keytool` and configure `application.properties` (see Section 9).
- **`Database settings are missing` / `Access denied for user 'root'`**: Copy `application.properties.example` to `application.properties` and verify `db.url`, `db.user`, and `db.password`.
- **`Unknown column 'c.schedule' in 'field list'`**: Your existing `university_db` was created before `schedule` was added; run `database/migration_add_course_schedule.sql` once.
- **`Invalid username or password` on seeded accounts**: `seed.sql` uses placeholder hashes; ensure valid BCrypt hashes are set in `Users.password_hash` (or create accounts via Admin).
- **`Port 5050 is already in use by another process`**: Run `.\stop.ps1` if a previous managed server is running, or stop the conflicting listener / set `UNIVERSITY_PORT` to another port.
- **`mvn` not found on `PATH`**: Add Maven's `bin` directory (or `~/.m2/wrapper/dists/.../bin`) to `PATH` before running Maven directly.

---

## 15. Security Considerations and Deployment Requirements

- **Never commit secrets:** Keep `application.properties` and `certs/` out of version control (both are in `.gitignore`).
- **Private key hygiene:** Never copy `server-keystore.p12` to client machines; distribute only `client-truststore.p12` containing the public certificate.
- **Database isolation:** Run MySQL bound to localhost or a private server network; the JavaFX client never receives DB credentials or JDBC drivers.
- **Production deployment:** Replace self-signed development certificates with CA-signed or organization-issued certificates matching the production server's DNS/IP SAN, and configure secrets via environment variables (`UNIVERSITY_DB_PASSWORD`, `UNIVERSITY_TLS_KEYSTORE_PASSWORD`, `UNIVERSITY_TLS_TRUSTSTORE_PASSWORD`) rather than local `.properties` files.
