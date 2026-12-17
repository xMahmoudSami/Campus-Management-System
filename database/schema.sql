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

CREATE TABLE AuditLogs (
    audit_id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    admin_user_id  INT NULL,
    admin_username VARCHAR(50)  NOT NULL,
    admin_name     VARCHAR(100) NOT NULL,
    action_type    ENUM('CREATE', 'UPDATE', 'DELETE') NOT NULL,
    entity_type    ENUM('USER', 'COURSE', 'ENROLLMENT', 'GRADE', 'SYSTEM') NOT NULL,
    entity_id      INT NULL,
    target_label   VARCHAR(150) NOT NULL,
    description    VARCHAR(500) NOT NULL,
    metadata_json  TEXT,
    created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created_at (created_at DESC, audit_id DESC),
    INDEX idx_audit_admin_username (admin_username),
    INDEX idx_audit_action_entity (action_type, entity_type),
    CONSTRAINT fk_audit_admin_user FOREIGN KEY (admin_user_id) REFERENCES Users(user_id) ON DELETE SET NULL
);

CREATE TABLE Conversations (
    conversation_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_user_id    INT NOT NULL,
    instructor_user_id INT NOT NULL,
    created_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_conversation_pair (student_user_id, instructor_user_id),
    CONSTRAINT fk_conv_student    FOREIGN KEY (student_user_id)    REFERENCES Users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_conv_instructor FOREIGN KEY (instructor_user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE Messages (
    message_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    sender_user_id  INT NOT NULL,
    content         VARCHAR(2000) NOT NULL,
    sent_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_read         BOOLEAN NOT NULL DEFAULT FALSE,
    read_at         TIMESTAMP NULL,
    INDEX idx_messages_conv_sent (conversation_id, sent_at DESC, message_id DESC),
    INDEX idx_messages_unread (conversation_id, sender_user_id, is_read),
    CONSTRAINT fk_msg_conv   FOREIGN KEY (conversation_id) REFERENCES Conversations(conversation_id) ON DELETE CASCADE,
    CONSTRAINT fk_msg_sender FOREIGN KEY (sender_user_id)  REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE Notifications (
    notification_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipient_user_id   INT NOT NULL,
    notification_type   ENUM('GRADE_PUBLISHED', 'COURSE_UPDATED', 'CHAT_MESSAGE') NOT NULL,
    title               VARCHAR(150) NOT NULL,
    description         VARCHAR(500) NOT NULL,
    related_entity_type VARCHAR(40) NULL,
    related_entity_id   BIGINT NULL,
    is_read             BOOLEAN NOT NULL DEFAULT FALSE,
    read_at             TIMESTAMP NULL,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notif_recipient_created (recipient_user_id, created_at DESC, notification_id DESC),
    INDEX idx_notif_recipient_unread (recipient_user_id, is_read),
    CONSTRAINT fk_notif_recipient FOREIGN KEY (recipient_user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);




