-- Phase 1 tables (UC1 subject suggestions). Keep in sync with the JPA entities.
-- Phase 2 adds degree_requirement; Phase 3 adds study_plan.

CREATE TABLE IF NOT EXISTS app_user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,          -- STUDENT or ADVISOR
    student_id    VARCHAR(20)                     -- set only for students
);

CREATE TABLE IF NOT EXISTS student (
    id                  VARCHAR(20)  PRIMARY KEY, -- e.g. 22CS101
    name                VARCHAR(100) NOT NULL,
    program             VARCHAR(100) NOT NULL,
    semesters_completed INT          NOT NULL,
    advisor_name        VARCHAR(100)
);

CREATE TABLE IF NOT EXISTS course (
    code          VARCHAR(10)  PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    credits       INT          NOT NULL,
    course_type   VARCHAR(10)  NOT NULL,          -- CORE or ELECTIVE
    semester      INT          NOT NULL,          -- semester in which it is offered
    category      VARCHAR(20),                    -- elective area, e.g. AI, Web
    prerequisites VARCHAR(100)                    -- comma-separated course codes
);

CREATE TABLE IF NOT EXISTS enrollment (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id  VARCHAR(20) NOT NULL,
    course_code VARCHAR(10) NOT NULL,
    semester    INT         NOT NULL,
    grade       VARCHAR(2)  NOT NULL,
    CONSTRAINT uq_enrollment UNIQUE (student_id, course_code)
);

CREATE TABLE IF NOT EXISTS timetable (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    course_code VARCHAR(10) NOT NULL,
    day_of_week VARCHAR(3)  NOT NULL,             -- Mon..Fri
    start_hour  INT         NOT NULL,             -- 24h clock, one-hour slots
    CONSTRAINT uq_slot UNIQUE (course_code, day_of_week, start_hour)
);

CREATE TABLE IF NOT EXISTS chat_message (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id VARCHAR(20) NOT NULL,
    role       VARCHAR(10) NOT NULL,              -- user or assistant
    content    TEXT        NOT NULL,
    created_at TIMESTAMP(3) NOT NULL              -- milliseconds, so messages sort in order
);
