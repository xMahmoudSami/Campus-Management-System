use university_db;


-- ---------------------------------------------------------------------
-- Users (1 admin, 3 instructors, 5 students)
-- ---------------------------------------------------------------------
INSERT INTO Users (username, password_hash, full_name, email, role) VALUES
('admin1',    '$2a$10$examplehashplaceholder0000000000000000000000000000',  'Nadia Hassan',     'admin1@university.edu',     'ADMIN'),
('admin2',    '$2a$10$examplehashplaceholder0000000000000000000000000000',  'Menna Ahmed',     'menna.ahmed@university.edu',     'ADMIN'),
('instructor1',    '$2a$10$examplehashplaceholder0000000000000000000000000001', 'Dr. Omar Farouk',   'omar.farouk@university.edu', 'INSTRUCTOR'),
('instructor2',    '$2a$10$examplehashplaceholder0000000000000000000000000002', 'Dr. Mona Saeed',    'mona.saeed@university.edu',  'INSTRUCTOR'),
('instructor3',    '$2a$10$examplehashplaceholder0000000000000000000000000003', 'Dr. Karim Adel',    'karim.adel@university.edu',  'INSTRUCTOR'),
('student1',  '$2a$10$examplehashplaceholder0000000000000000000000000004',  'Youssef Ali',       'youssef.ali@university.edu', 'STUDENT'),
('student2',  '$2a$10$examplehashplaceholder0000000000000000000000000005',  'Laila Ibrahim',     'laila.ibrahim@university.edu','STUDENT'),
('student3',  '$2a$10$examplehashplaceholder0000000000000000000000000006',  'Hassan Mostafa',    'hassan.mostafa@university.edu','STUDENT'),
('student4',  '$2a$10$examplehashplaceholder0000000000000000000000000007',  'Sara Tarek',        'sara.tarek@university.edu',  'STUDENT'),
('student5',  '$2a$10$examplehashplaceholder0000000000000000000000000008',  'Ahmed Nabil',       'ahmed.nabil@university.edu', 'STUDENT');


-- ---------------------------------------------------------------------
-- Instructors (linked to Users)
-- ---------------------------------------------------------------------
INSERT INTO Instructors (user_id, department) VALUES
((SELECT user_id FROM Users WHERE username = 'instructor1'), 'Computer Science'),
((SELECT user_id FROM Users WHERE username = 'instructor2'), 'Information System'),
((SELECT user_id FROM Users WHERE username = 'instructor3'), 'Information Technology');


-- ---------------------------------------------------------------------
-- Students (linked to Users)
-- ---------------------------------------------------------------------
INSERT INTO Students (user_id, department, academic_year) VALUES
((SELECT user_id FROM Users WHERE username = 'student1'), 'Computer Science', 2),
((SELECT user_id FROM Users WHERE username = 'student2'), 'Computer Science', 3),
((SELECT user_id FROM Users WHERE username = 'student3'), 'Information System',1),
((SELECT user_id FROM Users WHERE username = 'student4'), 'Information Technology',2),
((SELECT user_id FROM Users WHERE username = 'student5'), 'Computer Science', 4);


-- ---------------------------------------------------------------------
-- Courses (one near-full course to exercise capacity/last-seat logic)
-- ---------------------------------------------------------------------
INSERT INTO Courses (course_name, description, capacity, instructor_id) VALUES
('Data Structures & Algorithms', 'Core CS course covering lists, trees, graphs, and algorithmic complexity.', 3,
    (SELECT instructor_id FROM Instructors i JOIN Users u ON i.user_id = u.user_id WHERE u.username = 'instructor1')),
('Database Systems', 'Relational modeling, SQL, transactions, and concurrency control.', 30,
    (SELECT instructor_id FROM Instructors i JOIN Users u ON i.user_id = u.user_id WHERE u.username = 'instructor1')),
('Linear Algebra', 'Vector spaces, matrices, eigenvalues, and linear transformations.', 25,
    (SELECT instructor_id FROM Instructors i JOIN Users u ON i.user_id = u.user_id WHERE u.username = 'instructor2')),
('Classical Mechanics', 'Newtonian mechanics, energy, momentum, and rotational dynamics.', 20,
    (SELECT instructor_id FROM Instructors i JOIN Users u ON i.user_id = u.user_id WHERE u.username = 'instructor3'));


-- ---------------------------------------------------------------------
-- Enrollments
-- "Data Structures & Algorithms" has capacity 3 and 2 active enrollments
-- below, leaving exactly one open seat -- useful for testing the
-- last-seat race condition in EnrollmentService.
-- ---------------------------------------------------------------------
INSERT INTO Enrollments (student_id, course_id, enrollment_date, status) VALUES
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student1'),
    (SELECT course_id FROM Courses WHERE course_name = 'Data Structures & Algorithms'), '2026-09-01', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student2'),
    (SELECT course_id FROM Courses WHERE course_name = 'Data Structures & Algorithms'), '2026-09-01', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student1'),
    (SELECT course_id FROM Courses WHERE course_name = 'Database Systems'), '2026-09-01', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student3'),
    (SELECT course_id FROM Courses WHERE course_name = 'Linear Algebra'), '2026-09-02', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student4'),
    (SELECT course_id FROM Courses WHERE course_name = 'Classical Mechanics'), '2026-09-02', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student5'),
    (SELECT course_id FROM Courses WHERE course_name = 'Database Systems'), '2026-09-03', 'ACTIVE'),
((SELECT student_id FROM Students s JOIN Users u ON s.user_id = u.user_id WHERE u.username = 'student5'),
    (SELECT course_id FROM Courses WHERE course_name = 'Linear Algebra'), '2026-09-03', 'DROPPED');


-- ---------------------------------------------------------------------
-- Grades (for a subset of completed/active enrollments)
-- ---------------------------------------------------------------------
INSERT INTO Grades (enrollment_id, grade, remarks) VALUES
((SELECT enrollment_id FROM Enrollments e
    JOIN Students s ON e.student_id = s.student_id JOIN Users u ON s.user_id = u.user_id
    JOIN Courses c ON e.course_id = c.course_id
    WHERE u.username = 'student1' AND c.course_name = 'Data Structures & Algorithms'),
    'A', 'Excellent performance on final project.'),
((SELECT enrollment_id FROM Enrollments e
    JOIN Students s ON e.student_id = s.student_id JOIN Users u ON s.user_id = u.user_id
    JOIN Courses c ON e.course_id = c.course_id
    WHERE u.username = 'student3' AND c.course_name = 'Linear Algebra'),
    'B+', 'Solid understanding, minor errors on midterm.');


