package com.university.client;

import com.university.client.controller.AdminDashboardController;
import com.university.client.controller.InstructorDashboardController;
import com.university.client.controller.LoginController;
import com.university.client.controller.StudentDashboardController;
import com.university.client.network.ServerConnection;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.Response;
import javafx.application.Application;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

public class ClientApp extends Application {
    private Stage stage;
    private ServerConnection connection;
    private Map<String, Object> user;
    private BorderPane shell;
    private TabPane tabs;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("Campus - Smart University");
        stage.setMinWidth(980);
        stage.setMinHeight(660);
        stage.setWidth(1240);
        stage.setHeight(800);
        stage.getIcons().clear();
        login();
        stage.show();
    }

    private void login() {
        try {
            stage.setScene(scene(loadView("login.fxml")));
        } catch (IOException e) {
            error("Unable to load the login screen: " + e.getMessage());
        }
    }

    public void submitLogin(String username, String password, Label status, Button submit) {
        if (username.isBlank() || password.isBlank()) {
            status.setText("Enter your username and password.");
            return;
        }
        submit.setDisable(true);
        status.setText("Connecting securely...");
        Task<Map<String, Object>> task = new Task<>() {
            @Override
            protected Map<String, Object> call() throws Exception {
                connection = new ServerConnection();
                Response r = connection.send(
                        ActionType.LOGIN,
                        Map.of("username", username.trim(), "password", password)
                );
                return cast(r.data());
            }
        };
        task.setOnSucceeded(e -> {
            user = cast(task.getValue().get("user"));
            dashboard();
        });
        task.setOnFailed(e -> {
            if (connection != null) {
                connection.close();
            }
            connection = null;
            Throwable ex = task.getException();
            status.setText(ex == null ? "Sign in failed" : ex.getMessage());
            submit.setDisable(false);
        });
        new Thread(task, "campus-login").start();
    }

    private void dashboard() {
        String role = str(user, "role");
        String name = str(user, "full_name");

        shell = new BorderPane();
        shell.getStyleClass().add("app-shell");

        VBox sidebar = new VBox(8);
        sidebar.setPadding(new Insets(26, 16, 20, 16));
        sidebar.setPrefWidth(235);
        sidebar.getStyleClass().add("sidebar");

        Label brand = new Label("CAMPUS");
        brand.getStyleClass().add("brand");
        Label brandSub = new Label("UNIVERSITY MANAGEMENT");
        brandSub.getStyleClass().add("brand-sub");
        Label section = new Label("WORKSPACE");
        section.getStyleClass().add("sidebar-label");
        sidebar.getChildren().addAll(brand, brandSub, new Separator(), section);

        String view = switch (role) {
            case "STUDENT" -> "student_dashboard.fxml";
            case "INSTRUCTOR" -> "instructor_dashboard.fxml";
            default -> "admin_dashboard.fxml";
        };

        Parent workspace;
        try {
            workspace = loadView(view);
        } catch (IOException e) {
            error("Unable to load the dashboard: " + e.getMessage());
            return;
        }

        for (Tab t : tabs.getTabs()) {
            Button nav = new Button(t.getText());
            nav.getStyleClass().add("nav-button");
            nav.setMaxWidth(Double.MAX_VALUE);
            nav.setOnAction(e -> tabs.getSelectionModel().select(t));
            sidebar.getChildren().add(nav);
        }

        Region push = new Region();
        VBox.setVgrow(push, Priority.ALWAYS);

        Label initials = new Label(name.isBlank() ? "U" : name.substring(0, 1).toUpperCase());
        initials.getStyleClass().add("avatar");
        Label identity = new Label(name + "\n" + (role == null ? "" : role.toLowerCase(Locale.ROOT)));
        identity.getStyleClass().add("identity");
        HBox profile = new HBox(10, initials, identity);
        profile.setAlignment(Pos.CENTER_LEFT);
        sidebar.getChildren().addAll(push, new Separator(), profile);

        HBox top = new HBox();
        top.setPadding(new Insets(18, 30, 18, 30));
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("topbar");

        VBox greeting = new VBox(3);
        Label pageTitle = new Label("Your campus, at a glance");
        pageTitle.getStyleClass().add("top-title");
        Label date = new Label("A little progress, every day.");
        date.getStyleClass().add("muted");
        greeting.getChildren().addAll(pageTitle, date);

        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);

        Button signOut = button("Sign out", false);
        signOut.setOnAction(e -> async(
                ActionType.LOGOUT,
                Map.of(),
                v -> resetToLogin(),
                m -> resetToLogin()
        ));
        top.getChildren().addAll(greeting, gap, signOut);

        shell.setLeft(sidebar);
        shell.setTop(top);
        shell.setCenter(workspace);
        BorderPane.setMargin(workspace, new Insets(18, 28, 25, 28));
        stage.setScene(scene(shell));
    }

    private void resetToLogin() {
        if (connection != null) {
            connection.close();
        }
        connection = null;
        user = null;
        login();
    }

    private Parent loadView(String file) throws IOException {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/university/client/view/" + file));
        loader.setControllerFactory(type -> {
            try {
                if (type == LoginController.class) {
                    return new LoginController(this);
                }
                if (type == StudentDashboardController.class) {
                    return new StudentDashboardController(this);
                }
                if (type == InstructorDashboardController.class) {
                    return new InstructorDashboardController(this);
                }
                if (type == AdminDashboardController.class) {
                    return new AdminDashboardController(this);
                }
                return type.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        return loader.load();
    }

    public void showStudentTabs(TabPane target) {
        tabs = target;
        studentTabs();
    }

    public void showInstructorTabs(TabPane target) {
        tabs = target;
        instructorTabs();
    }

    public void showAdminTabs(TabPane target) {
        tabs = target;
        adminTabs();
    }

    private void studentTabs() {
        Tab courses = tab("Course catalog");
        Tab mine = tab("My courses");
        Tab grades = tab("Grades");
        Tab profile = tab("Profile");

        VBox cv = page("Explore courses", "Find courses, review their schedule, and check available seats.");
        TextField search = new TextField();
        search.setPromptText("Search course or description");
        TextField deptFilter = new TextField();
        deptFilter.setPromptText("Department filter");
        TableView<Map<String, Object>> table = table(
                new String[]{"course_name", "description", "schedule", "instructor_name", "department", "seats_available", "enrolled_count"},
                new String[]{"Course", "Description", "Schedule", "Instructor", "Department", "Seats available", "Enrolled"}
        );
        Button find = button("Search", true);
        Button register = button("Register selected", true);
        HBox actions = new HBox(10, search, deptFilter, find, register);
        actions.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(search, Priority.ALWAYS);
        HBox.setHgrow(deptFilter, Priority.ALWAYS);
        cv.getChildren().addAll(actions, table);
        courses.setContent(cv);

        VBox mv = page("My courses", "Your current learning journey.");
        TableView<Map<String, Object>> mt = table(
                new String[]{"course_name", "instructor_name", "enrollment_date", "status", "grade"},
                new String[]{"Course", "Instructor", "Enrolled", "Status", "Grade"}
        );
        Button refresh = button("Refresh", false);
        Button drop = button("Drop selected", false);
        HBox mh = new HBox(10, refresh, drop);
        mv.getChildren().addAll(mh, mt);
        mine.setContent(mv);

        VBox gv = page("Your results", "Grades and instructor feedback in one place.");
        TableView<Map<String, Object>> gt = table(
                new String[]{"course_name", "grade", "remarks"},
                new String[]{"Course", "Grade", "Instructor remarks"}
        );
        Button refreshGrades = button("Refresh", false);
        gv.getChildren().addAll(refreshGrades, gt);
        grades.setContent(gv);

        Runnable load = () -> async(
                ActionType.GET_COURSES,
                Map.of("keyword", search.getText(), "dept", deptFilter.getText()),
                v -> setRows(table, v),
                this::error
        );
        Runnable refreshGradesTab = () -> async(ActionType.VIEW_GRADES, Map.of(), v -> setRows(gt, v), this::error);
        Runnable refreshMy = () -> async(ActionType.VIEW_GRADES, Map.of(), v -> {
            setRows(mt, v);
            setRows(gt, v);
        }, this::error);

        find.setOnAction(e -> load.run());
        search.setOnAction(e -> load.run());
        deptFilter.setOnAction(e -> load.run());
        refresh.setOnAction(e -> refreshMy.run());
        refreshGrades.setOnAction(e -> refreshGradesTab.run());

        register.setOnAction(e -> {
            var row = table.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Choose a course first.");
                return;
            }
            async(ActionType.REGISTER_COURSE, Map.of("courseId", num(row, "course_id")), v -> {
                info("Registration confirmed.");
                load.run();
                refreshMy.run();
            }, this::error);
        });

        drop.setOnAction(e -> {
            var row = mt.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Choose a course first.");
                return;
            }
            confirm("Drop this course?", () -> async(
                    ActionType.DROP_COURSE,
                    Map.of("courseId", num(row, "course_id")),
                    v -> {
                        info("Course dropped.");
                        refreshMy.run();
                        load.run();
                    },
                    this::error
            ));
        });

        load.run();
        refreshMy.run();

        VBox pv = page("Personal profile", "Keep your contact and study details current.");
        TextField full = field("Full name");
        TextField email = field("Email address");
        TextField dept = field("Department");
        TextField year = field("Academic year");
        Label username = new Label("@" + str(user, "username"));
        Button save = button("Save profile", true);
        pv.getChildren().addAll(username, full, email, dept, year, save);
        profile.setContent(pv);

        async(ActionType.GET_PROFILE, Map.of(), v -> {
            Map<String, Object> m = cast(v);
            full.setText(str(m, "full_name"));
            email.setText(str(m, "email"));
            dept.setText(str(m, "department"));
            year.setText(str(m, "academic_year"));
        }, this::error);

        save.setOnAction(e -> {
            try {
                int y = Integer.parseInt(year.getText().trim());
                async(
                        ActionType.UPDATE_PROFILE,
                        Map.of(
                                "fullName", full.getText(),
                                "email", email.getText(),
                                "department", dept.getText(),
                                "academicYear", y
                        ),
                        v -> info("Profile saved."),
                        this::error
                );
            } catch (NumberFormatException ex) {
                error("Academic year must be a number.");
            }
        });

        tabs.getTabs().addAll(courses, mine, grades, profile);
    }

    private void instructorTabs() {
        Tab assigned = tab("Assigned courses");
        Tab classes = tab("Class list & grades");

        VBox av = page("Your teaching", "Courses and enrollment at a glance.");
        TableView<Map<String, Object>> ct = table(
                new String[]{"course_name", "description", "capacity", "enrolled_count", "department"},
                new String[]{"Course", "Description", "Capacity", "Enrolled", "Department"}
        );
        Button refresh = button("Refresh", false);
        Button open = button("View class list", true);
        av.getChildren().addAll(new HBox(10, refresh, open), ct);
        assigned.setContent(av);

        Runnable load = () -> async(ActionType.GET_ASSIGNED_COURSES, Map.of(), v -> setRows(ct, v), this::error);
        refresh.setOnAction(e -> load.run());
        load.run();

        VBox cv = page("Class list", "Select a course to review students and record results.");
        ComboBox<Map<String, Object>> picker = new ComboBox<>();
        picker.setPromptText("Select assigned course");
        picker.setCellFactory(x -> new ListCell<>() {
            @Override
            protected void updateItem(Map<String, Object> m, boolean empty) {
                super.updateItem(m, empty);
                setText(empty || m == null ? "" : str(m, "course_name"));
            }
        });
        picker.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(Map<String, Object> m, boolean empty) {
                super.updateItem(m, empty);
                setText(empty || m == null ? "Select assigned course" : str(m, "course_name"));
            }
        });

        TableView<Map<String, Object>> roster = table(
                new String[]{"full_name", "email", "department", "academic_year", "grade", "remarks", "enrollment_id"},
                new String[]{"Student", "Email", "Department", "Year", "Grade", "Remarks", "Enrollment"}
        );
        TextField grade = field("Grade (e.g. A, B+)");
        TextField remarks = field("Remarks");
        Button save = button("Save grade", true);
        cv.getChildren().addAll(picker, roster, new HBox(10, grade, remarks, save));
        classes.setContent(cv);

        loadCourses(picker);

        open.setOnAction(e -> {
            var selected = ct.getSelectionModel().getSelectedItem();
            if (selected == null) {
                info("Select an assigned course first.");
                return;
            }
            picker.setValue(selected);
            showRoster(picker, roster);
            tabs.getSelectionModel().select(classes);
        });

        picker.setOnAction(e -> showRoster(picker, roster));
        roster.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, newRow) -> {
            if (newRow != null) {
                grade.setText(str(newRow, "grade"));
                remarks.setText(str(newRow, "remarks"));
            }
        });

        save.setOnAction(e -> {
            var row = roster.getSelectionModel().getSelectedItem();
            if (row == null) {
                error("Select a student row first.");
                return;
            }
            if (grade.getText().isBlank() || grade.getText().length() > 5) {
                error("Enter a grade of up to five characters.");
                return;
            }
            async(
                    ActionType.UPDATE_GRADE,
                    Map.of(
                            "enrollmentId", num(row, "enrollment_id"),
                            "grade", grade.getText().trim(),
                            "remarks", remarks.getText().trim()
                    ),
                    v -> {
                        info("Grade saved.");
                        showRoster(picker, roster);
                    },
                    this::error
            );
        });

        tabs.getTabs().addAll(assigned, classes);
    }

    private void loadCourses(ComboBox<Map<String, Object>> picker) {
        async(
                ActionType.GET_ASSIGNED_COURSES,
                Map.of(),
                v -> picker.setItems(FXCollections.observableArrayList(castList(v))),
                this::error
        );
    }

    private void showRoster(ComboBox<Map<String, Object>> picker, TableView<Map<String, Object>> roster) {
        if (picker.getValue() != null) {
            async(
                    ActionType.GET_CLASS_LIST,
                    Map.of("courseId", num(picker.getValue(), "course_id")),
                    v -> setRows(roster, v),
                    this::error
            );
        }
    }

    private void adminTabs() {
        Tab users = tab("People");
        Tab courses = tab("Courses");
        Tab reports = tab("Reports");

        VBox uv = page("People", "Manage student and instructor accounts.");
        TableView<Map<String, Object>> ut = table(
                new String[]{"user_id", "full_name", "username", "email", "role", "department", "academic_year"},
                new String[]{"ID", "Full name", "Username", "Email", "Role", "Department", "Year"}
        );
        Button add = button("Add account", true);
        Button edit = button("Edit selected", false);
        Button del = button("Delete selected", false);
        Button ur = button("Refresh", false);
        uv.getChildren().addAll(new HBox(10, add, edit, del, ur), ut);
        users.setContent(uv);

        refreshUsers(ut);
        ur.setOnAction(e -> refreshUsers(ut));
        add.setOnAction(e -> userDialog(null, () -> refreshUsers(ut)));
        edit.setOnAction(e -> {
            var row = ut.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select an account first.");
                return;
            }
            userDialog(row, () -> refreshUsers(ut));
        });
        del.setOnAction(e -> {
            var row = ut.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select an account first.");
                return;
            }
            confirm("Delete this account?", () -> async(
                    ActionType.MANAGE_USER,
                    Map.of("operation", "DELETE", "userId", num(row, "user_id"), "role", str(row, "role")),
                    v -> {
                        refreshUsers(ut);
                        info("Account deleted.");
                    },
                    this::error
            ));
        });

        VBox cv = page("Course catalog", "Set capacity, schedule, and instructor assignments.");
        TableView<Map<String, Object>> ct = table(
                new String[]{"course_id", "course_name", "description", "schedule", "capacity", "enrolled_count", "instructor_name"},
                new String[]{"ID", "Course", "Description", "Schedule", "Capacity", "Enrolled", "Instructor"}
        );
        Button ca = button("Add course", true);
        Button ce = button("Edit selected", false);
        Button cd = button("Delete selected", false);
        Button cr = button("Refresh", false);
        cv.getChildren().addAll(new HBox(10, ca, ce, cd, cr), ct);
        courses.setContent(cv);

        Runnable refreshC = () -> async(ActionType.GET_COURSES, Map.of(), v -> setRows(ct, v), this::error);
        refreshC.run();
        cr.setOnAction(e -> refreshC.run());
        ca.setOnAction(e -> courseDialog(null, refreshC));
        ce.setOnAction(e -> {
            var row = ct.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select a course first.");
                return;
            }
            courseDialog(row, refreshC);
        });
        cd.setOnAction(e -> {
            var row = ct.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select a course first.");
                return;
            }
            confirm("Delete this course and its enrollment records?", () -> async(
                    ActionType.DELETE_COURSE,
                    Map.of("courseId", num(row, "course_id")),
                    v -> {
                        refreshC.run();
                        info("Course deleted.");
                    },
                    this::error
            ));
        });

        VBox rv = page("University overview", "A live summary of enrollment and available seats.");
        VBox cards = new VBox(12);
        TableView<Map<String, Object>> rt = table(
                new String[]{"course_name", "capacity", "enrolled_count", "available_seats"},
                new String[]{"Course", "Capacity", "Enrolled", "Seats available"}
        );
        Button report = button("Refresh report", true);
        rv.getChildren().addAll(cards, report, rt);
        reports.setContent(rv);

        Runnable reload = () -> async(ActionType.GET_REPORTS, Map.of(), v -> {
            Map<String, Object> m = cast(v);
            cards.getChildren().setAll(metricRow("Students", str(m, "students"), "Active enrollments", str(m, "activeEnrollments")));
            setRows(rt, castList(m.get("courses")));
        }, this::error);
        report.setOnAction(e -> reload.run());
        reload.run();

        tabs.getTabs().addAll(users, courses, reports);
    }

    private void refreshUsers(TableView<Map<String, Object>> t) {
        async(ActionType.MANAGE_USER, Map.of("operation", "LIST_USERS"), v -> setRows(t, v), this::error);
    }

    private void userDialog(Map<String, Object> row, Runnable done) {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle(row == null ? "Add account" : "Edit account");
        GridPane g = grid();
        TextField name = field("Full name");
        TextField username = field("Username");
        TextField email = field("Email");
        PasswordField password = new PasswordField();
        password.setPromptText("Temporary password");
        password.setMaxWidth(420);
        TextField department = field("Department");
        TextField year = field("Academic year");
        ComboBox<String> role = new ComboBox<>(FXCollections.observableArrayList("STUDENT", "INSTRUCTOR"));
        role.setValue(row == null ? "STUDENT" : str(row, "role"));

        Runnable syncYearField = () -> {
            boolean isStudent = "STUDENT".equals(role.getValue());
            year.setDisable(!isStudent);
            if (!isStudent) {
                year.clear();
            }
        };
        role.setOnAction(e -> syncYearField.run());

        if (row != null) {
            name.setText(str(row, "full_name"));
            username.setText(str(row, "username"));
            email.setText(str(row, "email"));
            department.setText(str(row, "department"));
            year.setText(str(row, "academic_year"));
            role.setDisable(true);
            username.setDisable(true);
            password.setDisable(true);
        }
        syncYearField.run();

        g.addRow(0, new Label("Name"), name);
        g.addRow(1, new Label("Username"), username);
        g.addRow(2, new Label("Email"), email);
        g.addRow(3, new Label("Role"), role);
        g.addRow(4, new Label("Department"), department);
        g.addRow(5, new Label("Year"), year);
        g.addRow(6, new Label("Password"), password);
        d.getDialogPane().setContent(g);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        d.showAndWait().filter(x -> x == ButtonType.OK).ifPresent(x -> {
            try {
                Map<String, Object> p = new HashMap<>();
                p.put("operation", row == null ? "ADD" : "EDIT");
                p.put("fullName", name.getText());
                p.put("username", username.getText());
                p.put("email", email.getText());
                p.put("role", role.getValue());
                p.put("department", department.getText());
                p.put("password", password.getText());
                if ("STUDENT".equals(role.getValue())) {
                    int y = Integer.parseInt(year.getText().trim());
                    if (y < 1) {
                        error("Enter a positive whole number for academic year.");
                        return;
                    }
                    p.put("academicYear", y);
                }
                if (row != null) {
                    p.put("userId", num(row, "user_id"));
                }
                async(ActionType.MANAGE_USER, p, v -> {
                    done.run();
                    info("Account saved.");
                }, this::error);
            } catch (NumberFormatException ex) {
                error("Enter a positive whole number for academic year.");
            }
        });
    }

    private void courseDialog(Map<String, Object> row, Runnable done) {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle(row == null ? "Add course" : "Edit course");
        GridPane g = grid();
        TextField name = field("Course name");
        TextField desc = field("Description");
        TextField schedule = field("Schedule (e.g. Mon/Wed 10:00-11:30)");
        TextField capacity = field("Capacity");
        ComboBox<Map<String, Object>> instructors = new ComboBox<>();
        instructors.setPromptText("Optional instructor");
        instructors.setCellFactory(x -> new ListCell<>() {
            @Override
            protected void updateItem(Map<String, Object> m, boolean empty) {
                super.updateItem(m, empty);
                setText(empty || m == null ? "" : str(m, "full_name"));
            }
        });
        instructors.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(Map<String, Object> m, boolean empty) {
                super.updateItem(m, empty);
                setText(empty || m == null ? "Unassigned" : str(m, "full_name"));
            }
        });

        if (row != null) {
            name.setText(str(row, "course_name"));
            desc.setText(str(row, "description"));
            schedule.setText(str(row, "schedule"));
            capacity.setText(str(row, "capacity"));
        }

        async(ActionType.MANAGE_USER, Map.of("operation", "INSTRUCTORS"), v -> {
            List<Map<String, Object>> items = castList(v);
            instructors.setItems(FXCollections.observableArrayList(items));
            if (row != null && row.get("instructor_id") != null) {
                String selected = Objects.toString(row.get("instructor_id"));
                items.stream()
                        .filter(m -> Objects.toString(m.get("instructor_id")).equals(selected))
                        .findFirst()
                        .ifPresent(instructors::setValue);
            }
        }, this::error);

        g.addRow(0, new Label("Course name"), name);
        g.addRow(1, new Label("Description"), desc);
        g.addRow(2, new Label("Schedule"), schedule);
        g.addRow(3, new Label("Capacity"), capacity);
        g.addRow(4, new Label("Instructor"), instructors);
        d.getDialogPane().setContent(g);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        d.showAndWait().filter(x -> x == ButtonType.OK).ifPresent(x -> {
            try {
                int cap = Integer.parseInt(capacity.getText().trim());
                Map<String, Object> p = new HashMap<>();
                p.put("courseName", name.getText());
                p.put("description", desc.getText());
                p.put("schedule", schedule.getText());
                p.put("capacity", cap);
                if (instructors.getValue() != null) {
                    p.put("instructorId", instructors.getValue().get("instructor_id"));
                }
                if (row != null) {
                    p.put("courseId", num(row, "course_id"));
                }
                async(row == null ? ActionType.ADD_COURSE : ActionType.UPDATE_COURSE, p, v -> {
                    done.run();
                    info("Course saved.");
                }, this::error);
            } catch (NumberFormatException ex) {
                error("Enter a positive whole number for capacity.");
            }
        });
    }

    private void async(ActionType a, Map<String, Object> p, Consumer<Object> success, Consumer<String> fail) {
        Task<Object> t = new Task<>() {
            @Override
            protected Object call() throws Exception {
                return connection.send(a, p).data();
            }
        };
        t.setOnSucceeded(e -> success.accept(t.getValue()));
        t.setOnFailed(e -> {
            Throwable ex = t.getException();
            fail.accept(ex == null ? "Request failed" : ex.getMessage());
        });
        new Thread(t, "campus-" + a.name().toLowerCase(Locale.ROOT)).start();
    }

    private Scene scene(Parent root) {
        Scene s = new Scene(root);
        var css = getClass().getResource("/com/university/client/view/styles.css");
        if (css != null) {
            s.getStylesheets().add(css.toExternalForm());
        }
        return s;
    }

    private Tab tab(String name) {
        return new Tab(name);
    }

    private VBox page(String title, String subtitle) {
        VBox v = new VBox(16);
        v.setPadding(new Insets(12, 4, 10, 4));
        Label h = new Label(title);
        h.getStyleClass().add("page-title");
        Label sub = new Label(subtitle);
        sub.getStyleClass().add("muted");
        VBox heading = new VBox(5, h, sub);
        v.getChildren().add(heading);
        return v;
    }

    private TableView<Map<String, Object>> table(String[] keys, String[] names) {
        TableView<Map<String, Object>> t = new TableView<>();
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        t.setPlaceholder(new Label("Nothing to show yet"));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            TableColumn<Map<String, Object>, Object> c = new TableColumn<>(names[i]);
            c.setCellValueFactory(x -> new SimpleObjectProperty<>(x.getValue().get(key)));
            c.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(Object val, boolean empty) {
                    super.updateItem(val, empty);
                    setText(empty || val == null ? "" : val.toString());
                }
            });
            c.setMinWidth(90);
            t.getColumns().add(c);
        }
        VBox.setVgrow(t, Priority.ALWAYS);
        return t;
    }

    private void setRows(TableView<Map<String, Object>> t, Object v) {
        t.setItems(FXCollections.observableArrayList(castList(v)));
    }

    private VBox metricRow(String a, String av, String b, String bv) {
        HBox h = new HBox(14, metric(a, av), metric(b, bv));
        return new VBox(h);
    }

    private VBox metric(String label, String number) {
        VBox b = new VBox(7);
        b.setPadding(new Insets(18));
        b.getStyleClass().add("metric-card");
        Label k = new Label(label.toUpperCase(Locale.ROOT));
        k.getStyleClass().add("eyebrow");
        Label v = new Label(number);
        v.getStyleClass().add("metric-number");
        b.getChildren().addAll(k, v);
        HBox.setHgrow(b, Priority.ALWAYS);
        b.setMaxWidth(Double.MAX_VALUE);
        return b;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(text);
        b.getStyleClass().add(primary ? "primary-button" : "quiet-button");
        return b;
    }

    private TextField field(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        f.setMaxWidth(420);
        return f;
    }

    private GridPane grid() {
        GridPane g = new GridPane();
        g.setHgap(14);
        g.setVgap(12);
        g.setPadding(new Insets(18));
        return g;
    }

    private void info(String s) {
        new Alert(Alert.AlertType.INFORMATION, s, ButtonType.OK).showAndWait();
    }

    private void error(String s) {
        new Alert(Alert.AlertType.WARNING, s, ButtonType.OK).showAndWait();
    }

    private void confirm(String message, Runnable action) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        a.showAndWait().filter(x -> x == ButtonType.OK).ifPresent(x -> action.run());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Object v) {
        return (Map<String, Object>) v;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object v) {
        return v == null ? List.of() : (List<Map<String, Object>>) v;
    }

    private static String str(Map<String, Object> m, String k) {
        return Objects.toString(m.get(k), "");
    }

    private static int num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        if (o == null) {
            return 0;
        }
        return o instanceof Number n ? n.intValue() : Integer.parseInt(o.toString());
    }

    @Override
    public void stop() {
        if (connection != null) {
            connection.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
