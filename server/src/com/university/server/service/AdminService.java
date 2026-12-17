package com.university.server.service;

import com.university.server.dao.GradeDAO;
import com.university.server.dao.UserDAO;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class AdminService {
    private final UserDAO users = new UserDAO();
    private final CourseService courses = new CourseService();
    private final GradeDAO grades = new GradeDAO();

    public List<Map<String, Object>> users() throws SQLException {
        return users.users();
    }

    public void user(String op, Map<String, Object> data) throws SQLException {
        users.manage(op, data);
    }

    public void course(String op, Map<String, Object> data) throws SQLException {
        courses.course(op, data);
    }

    public Map<String, Object> reports() throws SQLException {
        return grades.reports();
    }

    public List<Map<String, Object>> instructors() throws SQLException {
        return courses.instructors();
    }
}
