
package com.university.server.service;

// Import Course Model and CourseDAO
import com.university.server.dao.CourseDAO;


import java.sql.*;
import java.util.List;


public class CourseService {

    // Create DAO object to communicate with the database
    private final CourseDAO courseDAO = new CourseDAO();


    // 1. Get All Courses
    public List<Course> getAllCourses() throws SQLException {

        return courseDAO.getAllCourses();
    }



    // 2. Get Course By ID
    public Course getCourseById(int courseId) throws SQLException {

        if (courseId <= 0) {
            return null;
        }

        return courseDAO.getCourseById(courseId);
    }




    // 3. Search courses by keyword or department
    public List<Course> searchCourses(String keyword, String department)
            throws SQLException {

        // Clean search inputs
        if (keyword != null) {
            keyword = keyword.trim();
        }

        if (department != null) {
            department = department.trim();
        }

        return courseDAO.searchCourses(keyword, department);
    }


    // 4. Get Instructor Courses
    public List<Course> getCoursesByInstructorId(int instructorId)
            throws SQLException {

        if (instructorId <= 0) {
            return List.of();
        }

        return courseDAO.getCoursesByInstructorId(instructorId);
    }


    // 5. Add Course

    public int addCourse(Course course) throws SQLException {

        // Check if course object is null
        if (course == null) {
            return -1;
        }

        // Validate course name
        if (course.getCourseName() == null ||
                course.getCourseName().trim().isEmpty()) {
            return -1;
        }

        // Validate capacity
        if (course.getCapacity() <= 0) {
            return -1;
        }

        // Validate instructor ID
        if (course.getInstructorId() <= 0) {
            return -1;
        }

        // Clean course name
        course.setCourseName(course.getCourseName().trim());

        // Insert course into database
        return courseDAO.insertCourse(course);
    }



    // 6. Update Course

    public boolean updateCourse(Course course) throws SQLException {

        // Validate course object
        if (course == null) {
            return false;
        }

        // Validate course ID
        if (course.getCourseId() <= 0) {
            return false;
        }

        // Validate course name
        if (course.getCourseName() == null ||
                course.getCourseName().trim().isEmpty()) {
            return false;
        }

        // Validate capacity
        if (course.getCapacity() <= 0) {
            return false;
        }

        // Validate instructor ID
        if (course.getInstructorId() <= 0) {
            return false;
        }

        course.setCourseName(course.getCourseName().trim());

        return courseDAO.updateCourse(course);
    }


    // 7. Assign Instructor
    // Assign or reassign an instructor to a course
    public boolean assignInstructor(int courseId, int instructorId)
            throws SQLException {

        if (courseId <= 0 || instructorId <= 0) {
            return false;
        }

        return courseDAO.assignInstructor(courseId, instructorId);
    }



    // 8. Delete Course

    public boolean deleteCourse(int courseId) throws SQLException {

        if (courseId <= 0) {
            return false;
        }

        return courseDAO.deleteCourse(courseId);
    }



    // 9. Get Enrolled Count

    public int getEnrolledCount(int courseId) throws SQLException {

        if (courseId <= 0) {
            return 0;
        }

        return courseDAO.getEnrolledCount(courseId);
    }


    // 10. Check Available Seats

    public boolean hasAvailableSeat(int courseId) throws SQLException {

        if (courseId <= 0) {
            return false;
        }

        return courseDAO.hasAvailableSeat(courseId);
    }


     // 11. Validate Grade Entry

    // Check if an instructor is allowed to enter a grade
    // for a course assigned to that instructor

    public boolean validateGradeEntry(
            int instructorId,
            int courseId,
            double grade) throws SQLException {

        // Validate IDs
        if (instructorId <= 0 || courseId <= 0) {
            return false;
        }

        // Validate grade range (assuming 0 to 100)
        if (grade < 0 || grade > 100) {
            return false;
        }

        // Get course information
        Course course = courseDAO.getCourseById(courseId);

        // Check if course exists
        if (course == null) {
            return false;
        }

        // Check if this course belongs to the instructor
        if (course.getInstructorId() != instructorId) {
            return false;
        }

        return true;
    }
}
