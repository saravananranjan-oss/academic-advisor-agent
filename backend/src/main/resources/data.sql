-- Sample data for the UC1 demo. INSERT IGNORE keeps it safe to run on every start.
-- Built-in problems for the demo:
--   1. CS511 Machine Learning needs MA301, which Arun (22CS101) has NOT passed.
--   2. CS512 Web Technologies and CS513 Cloud Computing both meet on Tue at 10:00.

INSERT IGNORE INTO student (id, name, program, semesters_completed, advisor_name) VALUES
('22CS101', 'Arun Kumar',    'B.E. Computer Science', 4, 'Dr. Meena S.'),
('22CS114', 'Divya Prakash', 'B.E. Computer Science', 4, 'Dr. Meena S.');

-- Semesters 1-4 (already completed)
INSERT IGNORE INTO course (code, name, credits, course_type, semester, category, prerequisites) VALUES
('MA101', 'Engineering Mathematics I', 4, 'CORE', 1, NULL, NULL),
('PH101', 'Engineering Physics', 3, 'CORE', 1, NULL, NULL),
('CS101', 'Programming in C', 4, 'CORE', 1, NULL, NULL),
('EN101', 'Technical English', 3, 'CORE', 1, NULL, NULL),
('ME101', 'Engineering Graphics', 3, 'CORE', 1, NULL, NULL),
('MA102', 'Engineering Mathematics II', 4, 'CORE', 2, NULL, 'MA101'),
('CS102', 'Digital Logic', 3, 'CORE', 2, NULL, NULL),
('CS103', 'Python Programming', 3, 'CORE', 2, NULL, 'CS101'),
('CY101', 'Engineering Chemistry', 3, 'CORE', 2, NULL, NULL),
('EE101', 'Basic Electrical Engineering', 3, 'CORE', 2, NULL, NULL),
('MA201', 'Discrete Mathematics', 4, 'CORE', 3, NULL, 'MA102'),
('CS201', 'Data Structures', 4, 'CORE', 3, NULL, 'CS101'),
('CS202', 'Computer Organization', 3, 'CORE', 3, NULL, 'CS102'),
('CS204', 'Object Oriented Programming', 3, 'CORE', 3, NULL, 'CS101'),
('CS205', 'Database Management Systems', 4, 'CORE', 3, NULL, 'CS201'),
('CS301', 'Design and Analysis of Algorithms', 4, 'CORE', 4, NULL, 'CS201'),
('CS302', 'Computer Architecture', 3, 'CORE', 4, NULL, 'CS202'),
('CS303', 'Software Engineering', 3, 'CORE', 4, NULL, NULL),
('CS304', 'Microprocessors', 3, 'CORE', 4, NULL, 'CS202'),
('MA202', 'Numerical Methods', 3, 'CORE', 4, NULL, 'MA102'),
('HS201', 'Environmental Science', 2, 'CORE', 4, NULL, NULL);

-- Semester 5 offerings
INSERT IGNORE INTO course (code, name, credits, course_type, semester, category, prerequisites) VALUES
('CS501', 'Operating Systems', 4, 'CORE', 5, NULL, 'CS201,CS302'),
('CS502', 'Computer Networks', 4, 'CORE', 5, NULL, 'CS202'),
('CS503', 'Theory of Computation', 4, 'CORE', 5, NULL, 'MA201'),
('MA301', 'Probability and Statistics', 3, 'CORE', 5, NULL, 'MA102'),
('CS511', 'Machine Learning', 3, 'ELECTIVE', 5, 'AI', 'MA301,CS103'),
('CS512', 'Web Technologies', 3, 'ELECTIVE', 5, 'Web', 'CS204'),
('CS513', 'Cloud Computing', 3, 'ELECTIVE', 5, 'Cloud', 'CS205'),
('CS514', 'Mobile App Development', 3, 'ELECTIVE', 5, 'Mobile', 'CS204');

INSERT IGNORE INTO timetable (course_code, day_of_week, start_hour) VALUES
('CS501', 'Mon', 9), ('CS501', 'Wed', 9), ('CS501', 'Fri', 9),
('CS502', 'Mon', 10), ('CS502', 'Thu', 9), ('CS502', 'Fri', 10),
('CS503', 'Tue', 9), ('CS503', 'Wed', 10), ('CS503', 'Thu', 10),
('MA301', 'Mon', 11), ('MA301', 'Wed', 11),
('CS511', 'Tue', 11), ('CS511', 'Thu', 11),
('CS512', 'Tue', 10), ('CS512', 'Fri', 11),
('CS513', 'Tue', 10), ('CS513', 'Thu', 14),
('CS514', 'Mon', 14), ('CS514', 'Wed', 14);

-- Arun Kumar (22CS101): has NOT taken MA301
INSERT IGNORE INTO enrollment (student_id, course_code, semester, grade) VALUES
('22CS101', 'MA101', 1, 'A'), ('22CS101', 'PH101', 1, 'B+'), ('22CS101', 'CS101', 1, 'A'),
('22CS101', 'EN101', 1, 'A'), ('22CS101', 'ME101', 1, 'B'),
('22CS101', 'MA102', 2, 'B+'), ('22CS101', 'CS102', 2, 'A'), ('22CS101', 'CS103', 2, 'A+'),
('22CS101', 'CY101', 2, 'B'), ('22CS101', 'EE101', 2, 'B+'),
('22CS101', 'MA201', 3, 'A'), ('22CS101', 'CS201', 3, 'A'), ('22CS101', 'CS202', 3, 'B+'),
('22CS101', 'CS204', 3, 'A'), ('22CS101', 'CS205', 3, 'A'),
('22CS101', 'CS301', 4, 'B+'), ('22CS101', 'CS302', 4, 'B'), ('22CS101', 'CS303', 4, 'A'),
('22CS101', 'CS304', 4, 'B+'), ('22CS101', 'MA202', 4, 'B'), ('22CS101', 'HS201', 4, 'A');

-- Divya Prakash (22CS114): same path but HAS passed MA301 (used in the guardrail test)
INSERT IGNORE INTO enrollment (student_id, course_code, semester, grade) VALUES
('22CS114', 'MA101', 1, 'A'), ('22CS114', 'CS101', 1, 'A+'), ('22CS114', 'MA102', 2, 'A'),
('22CS114', 'CS102', 2, 'A'), ('22CS114', 'CS103', 2, 'A'), ('22CS114', 'MA201', 3, 'B+'),
('22CS114', 'CS201', 3, 'A'), ('22CS114', 'CS202', 3, 'A'), ('22CS114', 'CS204', 3, 'A'),
('22CS114', 'CS205', 3, 'B+'), ('22CS114', 'CS302', 4, 'A'), ('22CS114', 'MA301', 4, 'A');
