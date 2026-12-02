# CourseCraft

CourseCraft is a course planning and bottleneck analysis web application for San Jose State University students.

- **Course:** CS 157A, Team 1
- **Team:** Bao Tran, Travis Yan, Michael Hoshen

## Features

- **Course catalog:** Search courses by code, title, or GE area, filter by term and open seats, and see bottleneck risk levels.
- **Course details:** View course descriptions, prerequisite groups, course exclusions, active sections, and bottleneck risk level.
- **My transcript:** Upload an SJSU MyProgress HTML transcript or mark courses manually, then track roadmap progress, GE areas, and elective groups.
- **My plan:** Build a multi-term course plan with checks for prerequisites, unit limits, course exclusions, and upper-division GE rules, or generate a plan preview automatically.
- **Profile:** Set your major, catalog year, expected graduation term, and placement scores.
- **Admin sections:** Manage course sections, add enrollment snapshots, and recompute bottleneck risk scores.

## Tech stack

- Java 21 (Jakarta Servlet and JSP)
- Apache Tomcat 10.1
- MySQL with JDBC and Tomcat DBCP
- JUnit 6 for unit and database tests

## Project layout

- `sql/schema.sql`: Database schema (27 tables) and local `coursecraft` MySQL user.
- `sql/seed.sql`: Sample majors, roadmaps, courses, sections, and demo accounts.
- `sql/sample-transcript-casey-quinn.html`: Sample MyProgress HTML file for testing transcript upload.
- `src/main/java/com/coursecraft/`: Servlets, filters, services, DAOs, models, and utilities.
- `src/main/webapp/`: JSP views, tag files, CSS, JavaScript, and web configuration.
- `src/test/java/com/coursecraft/`: JUnit 6 tests.
- `docs/meeting-minutes/`: Weekly team meeting notes.

## Running locally

Install JDK 21, Apache Tomcat 10.1, and MySQL Community Server.

### 1. Load the database

Run `sql/schema.sql` and `sql/seed.sql` as a MySQL admin user in MySQL Workbench or from the terminal:

```sh
mysql -u root -p < sql/schema.sql
mysql -u root -p < sql/seed.sql
```

`sql/schema.sql` rebuilds the `coursecraft` database and creates the `coursecraft` MySQL user with password `coursecraft_dev`.
Run both files again after pulling changes to either SQL file.

### 2. Run the app

#### Eclipse

1. Right-click the project and select **Run As > Run on Server**.
2. Choose **Tomcat v10.1**.
3. Open `http://localhost:8080/CourseCraft/`.

#### VS Code or standalone Tomcat

Compile the Java source files into `src/main/webapp/WEB-INF/classes` before you deploy `src/main/webapp` to Tomcat.
From the repository root in Git Bash, set `TC` to your Tomcat folder and run:

```sh
TC="C:/apache-tomcat-10.1.59"
javac --release 21 -cp "$TC/lib/*;src/main/webapp/WEB-INF/lib/*" -d src/main/webapp/WEB-INF/classes $(find src/main/java -name '*.java')
```

On macOS or Linux, replace `;` with `:` in the classpath.
Recompile and restart Tomcat after each change to a `.java` file.
Open `http://localhost:8080/coursecraft/` (the path matches your deployed folder name).

### 3. Sign in with a sample account

`sql/seed.sql` includes 15 sample student accounts and 1 admin account, all with password `password123`.

- **Student example:** `jordan.lee@example.com` (Computer Science)
- **Admin account:** `admin@example.com`

You can also register a new account on the Create account page and test transcript upload with `sql/sample-transcript-casey-quinn.html`.

## Running tests

Tests live in `src/test/java` and use JUnit 6 (`lib/test/junit-platform-console-standalone-6.1.3.jar`).
Start local MySQL and load `sql/schema.sql` and `sql/seed.sql` before running the test suite.

From the repository root in Git Bash, set `TC` to your Tomcat folder, compile, and run:

```sh
TC="C:/apache-tomcat-10.1.59"
CP="$TC/lib/*;src/main/webapp/WEB-INF/lib/*;lib/test/*"
javac --release 21 -d build/test-classes -cp "$CP" $(find src/main/java src/test/java -name '*.java')
java -cp "build/test-classes;$CP" org.junit.platform.console.ConsoleLauncher execute --scan-class-path
```

On macOS or Linux, replace `;` with `:` in the classpath.
`lib/test/tomcat-juli-10.1.59.jar` provides Tomcat's logging library for standalone test runs.
In Eclipse, right-click `src/test/java` or any test class and select **Run As > JUnit Test**.
