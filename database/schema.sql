CREATE DATABASE IF NOT EXISTS university_db;

use university_db;

CREATE TABLE Users (
    user_id       INT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    email         VARCHAR(100) NOT NULL UNIQUE,
    role          ENUM('STUDENT', 'INSTRUCTOR', 'ADMIN') NOT NULL
);

CREATE TABLE Students (
    student_id    INT AUTO_INCREMENT PRIMARY KEY,
    user_id       INT NOT NULL UNIQUE,
    department    VARCHAR(100) NOT NULL,
    academic_year INT NOT NULL,
    CONSTRAINT fk_students_user FOREIGN KEY (user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE Instructors (
    instructor_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id       INT NOT NULL UNIQUE,
    department    VARCHAR(100) NOT NULL,
    CONSTRAINT fk_instructors_user FOREIGN KEY (user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE Courses (
    course_id     INT AUTO_INCREMENT PRIMARY KEY,
    course_name   VARCHAR(150) NOT NULL,
    description   TEXT,
    schedule      VARCHAR(255),
    capacity      INT NOT NULL CHECK (capacity > 0),
    instructor_id INT,
    CONSTRAINT fk_courses_instructor FOREIGN KEY (instructor_id) REFERENCES Instructors(instructor_id) ON DELETE SET NULL
);

CREATE TABLE Enrollments (
    enrollment_id   INT AUTO_INCREMENT PRIMARY KEY,
    student_id      INT NOT NULL,
    course_id       INT NOT NULL,
    enrollment_date DATE NOT NULL,
    status          ENUM('ACTIVE', 'DROPPED') NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT uq_enrollment UNIQUE (student_id, course_id),
    CONSTRAINT fk_enrollments_student FOREIGN KEY (student_id) REFERENCES Students(student_id) ON DELETE CASCADE,
    CONSTRAINT fk_enrollments_course  FOREIGN KEY (course_id)  REFERENCES Courses(course_id)  ON DELETE CASCADE
);

CREATE TABLE Grades (
    grade_id      INT AUTO_INCREMENT PRIMARY KEY,
    enrollment_id INT NOT NULL UNIQUE,
    grade         VARCHAR(5),
    remarks       VARCHAR(255),
    CONSTRAINT fk_grades_enrollment FOREIGN KEY (enrollment_id) REFERENCES Enrollments(enrollment_id) ON DELETE CASCADE
);


