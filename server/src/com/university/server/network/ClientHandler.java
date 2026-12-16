package com.university.server.network;

import com.university.server.service.*;
import com.university.shared.protocol.*;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.util.Map;

/** One runnable handler per connected client socket. */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final AuthService authService;
    private final CourseService courseService;
    private final EnrollmentService enrollmentService;
    private final AdminService adminService;

    public ClientHandler(Socket socket, AuthService authService, CourseService courseService,
            EnrollmentService enrollmentService, AdminService adminService) {
        this.socket = socket;
        this.authService = authService;
        this.courseService = courseService;
        this.enrollmentService = enrollmentService;
        this.adminService = adminService;
    }

    @Override
    public void run() {
        try (Socket client = socket;
                DataInputStream in = new DataInputStream(client.getInputStream());
                DataOutputStream out = new DataOutputStream(client.getOutputStream())) {
            while (!client.isClosed()) {
                try {
                    Request request = Request.decode(ProtocolIO.read(in));
                    Response response;
                    try {
                        response = dispatch(request);
                    } catch (Exception e) {
                        response = Response.error("Request failed: " + safeMessage(e));
                    }
                    ProtocolIO.write(out, response.encode());
                } catch (EOFException disconnected) {
                    break; // Client closed its side of the connection normally.
                } catch (IOException io) {
                    break; // A broken socket belongs to this client only.
                } catch (IllegalArgumentException malformed) {
                    ProtocolIO.write(out, Response.error("Malformed request").encode());
                }
            }
        } catch (IOException e) {
            System.err.println("Client connection closed: " + safeMessage(e));
        }
    }

    private Response dispatch(Request r) {
        Map<String, String> p = r.getPayload();
        return switch (r.getAction()) {
            case LOGIN -> authService.login(p.get("username"), p.get("password"));
            case LOGOUT -> authService.logout(p.getOrDefault("token", r.getUserId()));
            case GET_COURSES -> courseService.getCourses(p.get("keyword"), p.get("dept"));
            case REGISTER_COURSE ->
                requireStudent(r, () -> enrollmentService.registerCourse(p.get("student_id"), p.get("course_id")));
            case DROP_COURSE ->
                requireStudent(r, () -> enrollmentService.dropCourse(p.get("student_id"), p.get("course_id")));
            case GET_ASSIGNED_COURSES ->
                requireRole(r, "INSTRUCTOR", () -> courseService.getAssignedCourses(p.get("instructor_id")));
            case GET_CLASS_LIST -> requireRole(r, "INSTRUCTOR",
                    () -> courseService.getClassList(p.get("instructor_id"), p.get("course_id")));
            case UPDATE_GRADE -> requireRole(r, "INSTRUCTOR", () -> courseService.updateGrade(p.get("instructor_id"),
                    p.get("enrollment_id"), p.get("grade"), p.get("remarks")));
            case MANAGE_USER -> requireRole(r, "ADMIN", () -> adminService.manageUser(p.get("operation"), p));
            case ADD_COURSE -> requireRole(r, "ADMIN", () -> adminService.addCourse(p));
            case UPDATE_COURSE -> requireRole(r, "ADMIN", () -> adminService.updateCourse(p));
            case DELETE_COURSE -> requireRole(r, "ADMIN", () -> adminService.deleteCourse(p.get("course_id")));
            case GET_REPORTS -> requireRole(r, "ADMIN", () -> adminService.getReports(p.get("report_type")));
            default -> Response.error("This operation is not wired yet: " + r.getAction());
        };
    }

    private Response requireStudent(Request r, java.util.function.Supplier<Response> action) {
        return requireRole(r, "STUDENT", action);
    }

    private Response requireRole(Request r, String role, java.util.function.Supplier<Response> action) {
        String token = r.get("token");
        Map<String, String> user = authService.getSessionUser(token);
        if (user == null)
            return Response.error("Authentication required");
        if (!role.equalsIgnoreCase(user.get("role")))
            return Response.error("Permission denied");
        return action.get();
    }

    private static String safeMessage(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
