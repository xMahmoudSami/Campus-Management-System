package com.university.server.network;

import com.university.server.dao.UserDAO;
import com.university.server.service.AdminService;
import com.university.server.service.AuthService;
import com.university.server.service.ChatService;
import com.university.server.service.CourseService;
import com.university.server.service.EnrollmentService;
import com.university.server.service.NotificationService;
import com.university.server.service.ReportService;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.ProtocolCodec;
import com.university.shared.protocol.Request;
import com.university.shared.protocol.Response;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

// Per-connection request loop that authenticates sessions and dispatches protocol actions
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final AuthService auth;
    private final CourseService courses = new CourseService();
    private final EnrollmentService enrollments = new EnrollmentService();
    private final AdminService admin;
    private final ReportService reportService = new ReportService();
    private final ChatService chatService;
    private final NotificationService notificationService;
    private String activeToken;

    public ClientHandler(Socket socket, AuthService auth) {
        this(socket, auth, new AdminService(), new ChatService(), new NotificationService());
    }

    public ClientHandler(Socket socket, AuthService auth, AdminService admin) {
        this(socket, auth, admin, new ChatService(), new NotificationService());
    }

    public ClientHandler(
            Socket socket,
            AuthService auth,
            AdminService admin,
            ChatService chatService,
            NotificationService notificationService) {
        this.socket = socket;
        this.auth = auth;
        this.admin = admin;
        this.chatService = chatService;
        this.notificationService = notificationService;
    }

    // Read framed requests until client disconnect or idle timeout, cleaning up session on exit
    @Override
    public void run() {
        try (socket;
             DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            while (true) {
                final Request req;
                try {
                    req = ProtocolCodec.read(in, Request.class);
                    if (req == null || req.action() == null || req.payload() == null) {
                        throw new IOException("Request must include an action and payload");
                    }
                } catch (EOFException e) {
                    break;
                } catch (IOException | RuntimeException e) {
                    try {
                        ProtocolCodec.write(out, Response.error("Malformed request: " + message(e)));
                    } catch (IOException writeFailure) {
                        System.err.println("Could not return malformed-request error: " + writeFailure.getMessage());
                    }
                    break;
                }

                try {
                    ProtocolCodec.write(out, dispatch(req));
                } catch (SQLException | RuntimeException e) {
                    ProtocolCodec.write(out, Response.error(message(e)));
                }
            }
        } catch (SocketTimeoutException e) {
            System.err.println("Client idle timeout: " + socket.getRemoteSocketAddress());
        } catch (IOException e) {
            System.err.println("Client disconnected: " + e.getMessage());
        } finally {
            if (activeToken != null) {
                auth.logout(activeToken);
            }
        }
    }

    // Authorize session/role and route each ActionType to its service
    private Response dispatch(Request r) throws SQLException {
        Map<String, Object> p = r.payload();

        if (r.action() == ActionType.LOGIN) {
            Map<String, Object> data = auth.login(
                    str(p, "username"),
                    rawStr(p, "password"),
                    () -> !socket.isClosed()
            );
            if (activeToken != null) {
                auth.logout(activeToken);
            }
            activeToken = String.valueOf(data.get("token"));
            return Response.ok("Signed in", data);
        }

        if (r.action() == ActionType.LOGOUT) {
            auth.logout(r.token());
            if (Objects.equals(activeToken, r.token())) {
                activeToken = null;
            }
            return Response.ok("Signed out", null);
        }

        Map<String, Object> u = auth.session(r.token());
        if (u == null) {
            throw new SQLException("Session expired. Please sign in again.");
        }

        String role = String.valueOf(u.get("role"));
        int uid = num(u, "user_id", 0);
        if (r.userId() != 0 && r.userId() != uid) {
            throw new SQLException("Session user mismatch");
        }

        Object data = null;
        String msg = "Request completed";

        switch (r.action()) {
            case GET_COURSES -> data = courses.courses(str(p, "keyword"), str(p, "dept"));
            case GET_PROFILE -> {
                require(role, "STUDENT");
                data = new UserDAO().profile(uid);
            }
            case UPDATE_PROFILE -> {
                require(role, "STUDENT");
                new UserDAO().updateProfile(
                        uid,
                        str(p, "fullName"),
                        str(p, "email"),
                        str(p, "department"),
                        num(p, "academicYear", 1)
                );
                msg = "Profile updated";
            }
            case REGISTER_COURSE -> {
                require(role, "STUDENT");
                enrollments.register(num(u, "student_id", 0), num(p, "courseId", 0));
                msg = "Course registered";
            }
            case DROP_COURSE -> {
                require(role, "STUDENT");
                enrollments.drop(num(u, "student_id", 0), num(p, "courseId", 0));
                msg = "Course dropped";
            }
            case VIEW_GRADES -> {
                require(role, "STUDENT");
                data = enrollments.grades(num(u, "student_id", 0));
            }
            case GET_ASSIGNED_COURSES -> {
                require(role, "INSTRUCTOR");
                data = courses.assigned(num(u, "instructor_id", 0));
            }
            case GET_CLASS_LIST -> {
                require(role, "INSTRUCTOR");
                int course = num(p, "courseId", 0);
                if (courses.assigned(num(u, "instructor_id", 0))
                        .stream()
                        .noneMatch(x -> num(x, "course_id", 0) == course)) {
                    throw new SQLException("That course is not assigned to you");
                }
                data = courses.classList(course);
            }
            case UPDATE_GRADE -> {
                require(role, "INSTRUCTOR");
                int enrollment = num(p, "enrollmentId", 0);
                boolean allowed = false;
                for (var c : courses.assigned(num(u, "instructor_id", 0))) {
                    for (var row : courses.classList(num(c, "course_id", 0))) {
                        if (num(row, "enrollment_id", 0) == enrollment) {
                            allowed = true;
                        }
                    }
                }
                if (!allowed) {
                    throw new SQLException("That enrollment is not in one of your courses");
                }
                courses.grade(enrollment, str(p, "grade"), str(p, "remarks"));
                msg = "Grade saved";
            }
            case MANAGE_USER -> {
                require(role, "ADMIN");
                String op = str(p, "operation").toUpperCase(Locale.ROOT);
                switch (op) {
                    case "LIST_USERS" -> data = admin.users();
                    case "INSTRUCTORS" -> data = admin.instructors();
                    default -> {
                        admin.user(u, op, p);
                        msg = "User saved";
                    }
                }
            }
            case ADD_COURSE, UPDATE_COURSE, DELETE_COURSE -> {
                require(role, "ADMIN");
                String op = r.action() == ActionType.ADD_COURSE
                        ? "ADD"
                        : r.action() == ActionType.UPDATE_COURSE ? "UPDATE" : "DELETE";
                admin.course(u, op, p);
                msg = "Course saved";
            }
            case GET_REPORTS -> {
                require(role, "ADMIN");
                data = admin.reports();
            }
            case GET_ROLE_REPORT -> data = reportService.buildReport(u, str(p, "reportType"));
            case GET_CONNECTED_USERS -> {
                require(role, "ADMIN");
                data = auth.connectedUsers();
            }
            case GET_AUDIT_LOGS -> {
                require(role, "ADMIN");
                data = admin.auditLogs(p);
            }
            case GET_CHAT_CONVERSATIONS -> data = chatService.listConversations(uid, role);
            case GET_CHAT_MESSAGES -> data = chatService.getMessages(
                    uid,
                    role,
                    longNum(p, "conversationId", 0),
                    num(p, "peerUserId", 0),
                    num(p, "limit", 30),
                    num(p, "offset", 0)
            );
            case SEND_CHAT_MESSAGE -> {
                data = chatService.sendMessage(
                        uid,
                        role,
                        str(u, "full_name"),
                        longNum(p, "conversationId", 0),
                        num(p, "peerUserId", 0),
                        rawStr(p, "content")
                );
                msg = "Message sent";
            }
            case GET_NOTIFICATIONS -> data = notificationService.listForUser(
                    uid,
                    num(p, "limit", 25),
                    num(p, "offset", 0)
            );
            case GET_UNREAD_COUNTS -> {
                int unreadNotifs = notificationService.unreadCount(uid);
                int unreadMsgs = 0;
                if ("STUDENT".equals(role) || "INSTRUCTOR".equals(role)) {
                    Object total = chatService.listConversations(uid, role).get("totalUnread");
                    if (total instanceof Number n) {
                        unreadMsgs = n.intValue();
                    }
                }
                data = Map.of("unreadNotifications", unreadNotifs, "unreadMessages", unreadMsgs);
            }
            case MARK_NOTIFICATION_READ -> {
                notificationService.markRead(uid, longNum(p, "notificationId", 0));
                msg = "Notification marked as read";
            }
            case MARK_ALL_NOTIFICATIONS_READ -> {
                notificationService.markAllRead(uid);
                msg = "All notifications marked as read";
            }
            case CHANGE_PASSWORD -> {
                auth.changePassword(u, str(p, "username"), rawStr(p, "newPassword"));
                msg = "Password updated";
            }
            default -> throw new SQLException("Unsupported operation: " + r.action());
        }

        return Response.ok(msg, data);
    }

    // Enforce role-based access control on server-side handlers
    private static void require(String actual, String expected) throws SQLException {
        if (!actual.equals(expected)) {
            throw new SQLException("This action is not permitted for your role");
        }
    }

    private static String str(Map<String, Object> m, String k) {
        return Objects.toString(m.get(k), "").trim();
    }

    private static String rawStr(Map<String, Object> m, String k) {
        return Objects.toString(m.get(k), "");
    }

    private static int num(Map<String, Object> m, String k, int d) {
        Object x = m.get(k);
        return x == null ? d : Integer.parseInt(x.toString());
    }

    private static long longNum(Map<String, Object> m, String k, long d) {
        Object x = m.get(k);
        return x == null ? d : Long.parseLong(x.toString());
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? "Request failed" : e.getMessage();
    }
}
