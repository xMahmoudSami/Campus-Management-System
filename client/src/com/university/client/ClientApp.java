package com.university.client;

import com.university.client.controller.AdminDashboardController;
import com.university.client.controller.InstructorDashboardController;
import com.university.client.controller.LoginController;
import com.university.client.controller.StudentDashboardController;
import com.university.client.model.ReportExporter;
import com.university.client.model.TableFilter;
import com.university.client.network.ServerConnection;
import com.university.shared.protocol.ActionType;
import com.university.shared.protocol.Response;
import javafx.animation.FillTransition;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

// Main JavaFX desktop application shell, role dashboards, and background server communication
public class ClientApp extends Application {
    private static final String STYLESHEET = "/com/university/client/view/styles.css";

    private Stage stage;
    private ServerConnection connection;
    private Map<String, Object> user;
    private BorderPane shell;
    private TabPane tabs;
    private Timeline connectedUsersPoller;
    private Timeline unreadPoller;
    private Timeline chatPoller;
    private Button chatNavBtn;
    private Button notifNavBtn;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("Campus - Smart University");
        stage.setMinWidth(1040);
        stage.setMinHeight(680);
        stage.setWidth(1280);
        stage.setHeight(820);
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

    // Build main sidebar shell and load the role-specific dashboard FXML
    private void dashboard() {
        String role = str(user, "role");
        String name = str(user, "full_name");

        shell = new BorderPane();
        shell.getStyleClass().add("app-shell");

        VBox sidebar = new VBox(8);
        sidebar.setPadding(new Insets(26, 16, 20, 16));
        sidebar.setPrefWidth(240);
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

        tabs.getStyleClass().add("workspace-tabs");

        chatNavBtn = null;
        notifNavBtn = null;
        Map<Tab, Button> navButtons = new HashMap<>();
        for (Tab t : tabs.getTabs()) {
            Button nav = new Button(t.getText(), navIconForTab(t.getText()));
            nav.getStyleClass().add("nav-button");
            nav.setMaxWidth(Double.MAX_VALUE);
            nav.setOnAction(e -> tabs.getSelectionModel().select(t));
            sidebar.getChildren().add(nav);
            navButtons.put(t, nav);
            if ("Chat".equals(t.getText())) {
                chatNavBtn = nav;
            } else if ("Notifications".equals(t.getText())) {
                notifNavBtn = nav;
            }
        }
        startUnreadPoller();

        Runnable syncActiveNav = () -> {
            Tab selected = tabs.getSelectionModel().getSelectedItem();
            for (var entry : navButtons.entrySet()) {
                Button btn = entry.getValue();
                btn.getStyleClass().remove("nav-button-active");
                if (entry.getKey() == selected) {
                    btn.getStyleClass().add("nav-button-active");
                }
            }
        };
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> syncActiveNav.run());
        syncActiveNav.run();

        Region push = new Region();
        VBox.setVgrow(push, Priority.ALWAYS);

        Label initials = new Label(name.isBlank() ? "U" : name.substring(0, 1).toUpperCase(Locale.ROOT));
        initials.getStyleClass().add("avatar");
        String roleLabel = role == null ? "" : role.toLowerCase(Locale.ROOT);
        Label identity = new Label(name + "\n" + roleLabel);
        identity.getStyleClass().add("identity");

        Region profileSpacer = new Region();
        HBox.setHgrow(profileSpacer, Priority.ALWAYS);

        Color defaultLogoutColor = Color.web("#9fb8aa");
        Color hoverLogoutColor = Color.web("#ef5350");
        SVGPath logoutIcon = UiIcons.logoutShape("#9fb8aa");
        Group logoutGraphic = new Group(logoutIcon);
        logoutGraphic.setMouseTransparent(true);

        Button signOut = new Button();
        signOut.setGraphic(logoutGraphic);
        signOut.getStyleClass().add("sidebar-logout-btn");
        signOut.setTooltip(new Tooltip("Sign out"));
        signOut.setAccessibleText("Sign out");
        signOut.setOnMouseEntered(e -> {
            FillTransition ft = new FillTransition(Duration.millis(150), logoutIcon, defaultLogoutColor, hoverLogoutColor);
            ft.play();
        });
        signOut.setOnMouseExited(e -> {
            FillTransition ft = new FillTransition(Duration.millis(150), logoutIcon, hoverLogoutColor, defaultLogoutColor);
            ft.play();
        });
        signOut.setOnAction(e -> async(
                ActionType.LOGOUT,
                Map.of(),
                v -> resetToLogin(),
                m -> resetToLogin()
        ));

        HBox profile = new HBox(10, initials, identity, profileSpacer, signOut);
        profile.setAlignment(Pos.CENTER_LEFT);

        Button changePasswordBtn = new Button("Change password", UiIcons.lock("#e2eee6"));
        changePasswordBtn.getStyleClass().add("nav-button");
        changePasswordBtn.setMaxWidth(Double.MAX_VALUE);
        changePasswordBtn.setOnAction(e -> changePasswordDialog());

        sidebar.getChildren().addAll(push, changePasswordBtn, new Separator(), profile);

        shell.setLeft(sidebar);
        shell.setCenter(workspace);
        BorderPane.setMargin(workspace, new Insets(18, 26, 22, 26));
        stage.setScene(scene(shell));
    }

    private static Node navIconForTab(String title) {
        String lower = title == null ? "" : title.toLowerCase(Locale.ROOT);
        if (lower.contains("grade") || lower.contains("class")) {
            return UiIcons.grades("#e2eee6");
        }
        if (lower.contains("people") || lower.contains("profile")) {
            return UiIcons.users("#e2eee6");
        }
        if (lower.contains("report")) {
            return UiIcons.reports("#e2eee6");
        }
        if (lower.contains("audit")) {
            return UiIcons.activity("#e2eee6");
        }
        if (lower.contains("chat")) {
            return UiIcons.chat("#e2eee6");
        }
        if (lower.contains("notif")) {
            return UiIcons.bell("#e2eee6");
        }
        return UiIcons.courses("#e2eee6");
    }

    // Poll unread notification and chat counts in the background for sidebar badges
    private void startUnreadPoller() {
        stopUnreadPoller();
        Runnable poll = () -> {
            if (connection == null || user == null) {
                return;
            }
            async(ActionType.GET_UNREAD_COUNTS, Map.of(), v -> {
                Map<String, Object> m = cast(v);
                int unreadNotifs = num(m, "unreadNotifications");
                int unreadMsgs = num(m, "unreadMessages");
                if (notifNavBtn != null) {
                    notifNavBtn.setText(unreadNotifs > 0 ? "Notifications (" + unreadNotifs + ")" : "Notifications");
                }
                if (chatNavBtn != null) {
                    chatNavBtn.setText(unreadMsgs > 0 ? "Chat (" + unreadMsgs + ")" : "Chat");
                }
            }, msg -> { /* ignore transient poll errors */ });
        };
        poll.run();
        unreadPoller = new Timeline(new KeyFrame(Duration.seconds(8), e -> poll.run()));
        unreadPoller.setCycleCount(Timeline.INDEFINITE);
        unreadPoller.play();
    }

    private void stopUnreadPoller() {
        if (unreadPoller != null) {
            unreadPoller.stop();
            unreadPoller = null;
        }
        if (chatPoller != null) {
            chatPoller.stop();
            chatPoller = null;
        }
    }

    private void stopConnectedUsersPoller() {
        if (connectedUsersPoller != null) {
            connectedUsersPoller.stop();
            connectedUsersPoller = null;
        }
    }

    private void resetToLogin() {
        stopConnectedUsersPoller();
        stopUnreadPoller();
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

    // Build Student dashboard tabs (catalog, enrolled courses, grades, profile, reports, chat, notifications)
    private void studentTabs() {
        Tab coursesTab = tab("Course catalog");
        Tab myCoursesTab = tab("My courses");
        Tab gradesTab = tab("Grades");
        Tab profileTab = tab("Profile");
        Tab reportsTab = buildReportsTab(
                "Academic reports",
                "Preview and export your personal academic records, schedules, and grades.",
                List.of(
                        new ReportOption("STUDENT_ACADEMIC", "Academic & Grade Report"),
                        new ReportOption("STUDENT_ENROLLMENTS", "Enrolled Courses & Schedule")
                )
        );

        // --- Course Catalog ---
        VBox cv = page("Explore courses", "Search by keyword, department, instructor, or seat availability.");
        TextField catSearch = searchField("Search course, description, schedule, or instructor");
        ComboBox<String> catDept = filterBox("Department", List.of(TableFilter.ALL));
        ComboBox<String> catInstructor = filterBox("Instructor", List.of(TableFilter.ALL));
        ComboBox<String> catAvail = filterBox("Availability", List.of(TableFilter.ALL, TableFilter.AVAILABLE_ONLY, TableFilter.FULL_ONLY));
        Button catClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button catRefresh = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Button registerBtn = button("Register selected", "primary-button", UiIcons.plus("#ffffff"));
        Label catCount = resultCountLabel();

        TableView<Map<String, Object>> catalogTable = table(
                new String[]{"course_name", "description", "schedule", "instructor_name", "department", "seats_available", "enrolled_count"},
                new String[]{"Course", "Description", "Schedule", "Instructor", "Department", "Seats available", "Enrolled"}
        );
        ObservableList<Map<String, Object>> catalogMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> catalogFiltered = bindFilterable(
                catalogTable,
                catalogMaster,
                catCount,
                "courses",
                () -> row -> TableFilter.matchesKeyword(row, catSearch.getText(),
                        "course_name", "description", "schedule", "instructor_name", "department")
                        && TableFilter.matchesExactOrAll(row, "department", catDept.getValue())
                        && TableFilter.matchesExactOrAll(row, "instructor_name", catInstructor.getValue())
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", catAvail.getValue())
        );

        Runnable applyCatFilter = () -> updateFilter(catalogFiltered, catalogTable, catalogMaster, catCount, "courses",
                row -> TableFilter.matchesKeyword(row, catSearch.getText(),
                        "course_name", "description", "schedule", "instructor_name", "department")
                        && TableFilter.matchesExactOrAll(row, "department", catDept.getValue())
                        && TableFilter.matchesExactOrAll(row, "instructor_name", catInstructor.getValue())
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", catAvail.getValue()));

        catSearch.textProperty().addListener((o, a, b) -> applyCatFilter.run());
        catDept.setOnAction(e -> applyCatFilter.run());
        catInstructor.setOnAction(e -> applyCatFilter.run());
        catAvail.setOnAction(e -> applyCatFilter.run());
        catClear.setOnAction(e -> {
            catSearch.clear();
            catDept.setValue(TableFilter.ALL);
            catInstructor.setValue(TableFilter.ALL);
            catAvail.setValue(TableFilter.ALL);
            applyCatFilter.run();
        });

        HBox catFilters = filterBar(catSearch, catDept, catInstructor, catAvail, catClear);
        HBox catActions = actionRow(catCount, catRefresh, registerBtn);
        cv.getChildren().addAll(catFilters, catActions, catalogTable);
        coursesTab.setContent(cv);

        // --- My Courses ---
        VBox mv = page("My courses", "Track your active registrations and drop courses when needed.");
        TextField mySearch = searchField("Search enrolled course, instructor, or schedule");
        ComboBox<String> myGradeStatus = filterBox("Grade status", List.of(TableFilter.ALL, TableFilter.GRADED_ONLY, TableFilter.PENDING_ONLY));
        Button myClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button myRefresh = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Button dropBtn = button("Drop selected", "danger-button", UiIcons.trash("#8f352f"));
        Label myCount = resultCountLabel();

        TableView<Map<String, Object>> myTable = table(
                new String[]{"course_name", "schedule", "instructor_name", "enrollment_date", "status", "grade"},
                new String[]{"Course", "Schedule", "Instructor", "Enrolled", "Status", "Grade"}
        );
        ObservableList<Map<String, Object>> myMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> myFiltered = bindFilterable(
                myTable,
                myMaster,
                myCount,
                "enrollments",
                () -> row -> TableFilter.matchesKeyword(row, mySearch.getText(),
                        "course_name", "schedule", "instructor_name", "status")
                        && TableFilter.matchesGradeStatus(row, "grade", myGradeStatus.getValue())
        );

        Runnable applyMyFilter = () -> updateFilter(myFiltered, myTable, myMaster, myCount, "enrollments",
                row -> TableFilter.matchesKeyword(row, mySearch.getText(),
                        "course_name", "schedule", "instructor_name", "status")
                        && TableFilter.matchesGradeStatus(row, "grade", myGradeStatus.getValue()));

        mySearch.textProperty().addListener((o, a, b) -> applyMyFilter.run());
        myGradeStatus.setOnAction(e -> applyMyFilter.run());
        myClear.setOnAction(e -> {
            mySearch.clear();
            myGradeStatus.setValue(TableFilter.ALL);
            applyMyFilter.run();
        });

        mv.getChildren().addAll(filterBar(mySearch, myGradeStatus, myClear), actionRow(myCount, myRefresh, dropBtn), myTable);
        myCoursesTab.setContent(mv);

        // --- Grades ---
        VBox gv = page("Your results", "Grades and instructor feedback in one place.");
        TextField gradeSearch = searchField("Search course, grade, or instructor remarks");
        ComboBox<String> gradeStatus = filterBox("Status", List.of(TableFilter.ALL, TableFilter.GRADED_ONLY, TableFilter.PENDING_ONLY));
        Button gradeClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button refreshGrades = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Label gradeCount = resultCountLabel();

        TableView<Map<String, Object>> gradeTable = table(
                new String[]{"course_name", "grade", "remarks"},
                new String[]{"Course", "Grade", "Instructor remarks"}
        );
        ObservableList<Map<String, Object>> gradeMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> gradeFiltered = bindFilterable(
                gradeTable,
                gradeMaster,
                gradeCount,
                "results",
                () -> row -> TableFilter.matchesKeyword(row, gradeSearch.getText(), "course_name", "grade", "remarks")
                        && TableFilter.matchesGradeStatus(row, "grade", gradeStatus.getValue())
        );

        Runnable applyGradeFilter = () -> updateFilter(gradeFiltered, gradeTable, gradeMaster, gradeCount, "results",
                row -> TableFilter.matchesKeyword(row, gradeSearch.getText(), "course_name", "grade", "remarks")
                        && TableFilter.matchesGradeStatus(row, "grade", gradeStatus.getValue()));

        gradeSearch.textProperty().addListener((o, a, b) -> applyGradeFilter.run());
        gradeStatus.setOnAction(e -> applyGradeFilter.run());
        gradeClear.setOnAction(e -> {
            gradeSearch.clear();
            gradeStatus.setValue(TableFilter.ALL);
            applyGradeFilter.run();
        });

        gv.getChildren().addAll(filterBar(gradeSearch, gradeStatus, gradeClear), actionRow(gradeCount, refreshGrades), gradeTable);
        gradesTab.setContent(gv);

        // --- Data Loaders ---
        Runnable loadCatalog = () -> async(ActionType.GET_COURSES, Map.of(), v -> {
            List<Map<String, Object>> rows = castList(v);
            catalogMaster.setAll(rows);
            refreshOptions(catDept, TableFilter.distinctOptions(rows, "department", false));
            refreshOptions(catInstructor, TableFilter.distinctOptions(rows, "instructor_name", true));
            applyCatFilter.run();
        }, this::error);

        Runnable loadMyAndGrades = () -> async(ActionType.VIEW_GRADES, Map.of(), v -> {
            List<Map<String, Object>> rows = castList(v);
            myMaster.setAll(rows);
            gradeMaster.setAll(rows);
            applyMyFilter.run();
            applyGradeFilter.run();
        }, this::error);

        catRefresh.setOnAction(e -> loadCatalog.run());
        myRefresh.setOnAction(e -> loadMyAndGrades.run());
        refreshGrades.setOnAction(e -> loadMyAndGrades.run());

        registerBtn.setOnAction(e -> {
            var row = catalogTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Choose a course first.");
                return;
            }
            async(ActionType.REGISTER_COURSE, Map.of("courseId", num(row, "course_id")), v -> {
                info("Registration confirmed.");
                loadCatalog.run();
                loadMyAndGrades.run();
            }, this::error);
        });

        dropBtn.setOnAction(e -> {
            var row = myTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Choose a course first.");
                return;
            }
            confirm("Drop this course?", () -> async(
                    ActionType.DROP_COURSE,
                    Map.of("courseId", num(row, "course_id")),
                    v -> {
                        info("Course dropped.");
                        loadMyAndGrades.run();
                        loadCatalog.run();
                    },
                    this::error
            ));
        });

        loadCatalog.run();
        loadMyAndGrades.run();

        // --- Profile ---
        VBox pv = page("Personal profile", "Keep your contact and study details current.");
        VBox profileCard = new VBox(12);
        profileCard.getStyleClass().add("filter-bar");
        profileCard.setPadding(new Insets(20));
        profileCard.setMaxWidth(480);

        TextField full = field("Full name");
        TextField email = field("Email address");
        TextField dept = field("Department");
        TextField year = field("Academic year");
        Label username = new Label("@" + str(user, "username"));
        username.getStyleClass().add("eyebrow");
        Button save = button("Save profile", "primary-button", null);
        profileCard.getChildren().addAll(
                username,
                new Label("Full name"), full,
                new Label("Email address"), email,
                new Label("Department"), dept,
                new Label("Academic year"), year,
                save
        );
        pv.getChildren().add(profileCard);
        profileTab.setContent(pv);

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

        tabs.getTabs().addAll(coursesTab, myCoursesTab, gradesTab, profileTab, reportsTab, buildChatTab(), buildNotificationsTab("STUDENT"));
    }

    // Build Instructor dashboard tabs (assigned courses, per-course grading, reports, chat, notifications)
    private void instructorTabs() {
        Tab assignedTab = tab("Assigned courses");
        Tab classesTab = tab("Class list & grades");
        Tab reportsTab = buildReportsTab(
                "Teaching reports",
                "Preview and export your assigned courses, class rosters, and published grades.",
                List.of(
                        new ReportOption("INSTRUCTOR_COURSES", "Assigned Courses Summary"),
                        new ReportOption("INSTRUCTOR_ROSTER", "Enrolled Students & Grades")
                )
        );

        // --- Assigned Courses ---
        VBox av = page("Your teaching", "Search your assigned courses and review enrollment capacity.");
        TextField assignSearch = searchField("Search course, description, schedule, or department");
        ComboBox<String> assignAvail = filterBox("Availability", List.of(TableFilter.ALL, TableFilter.AVAILABLE_ONLY, TableFilter.FULL_ONLY));
        Button assignClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button refreshAssigned = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Button openRosterBtn = button("View class list", "primary-button", UiIcons.users("#ffffff"));
        Label assignCount = resultCountLabel();

        TableView<Map<String, Object>> assignedTable = table(
                new String[]{"course_name", "description", "schedule", "capacity", "enrolled_count", "department"},
                new String[]{"Course", "Description", "Schedule", "Capacity", "Enrolled", "Department"}
        );
        ObservableList<Map<String, Object>> assignedMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> assignedFiltered = bindFilterable(
                assignedTable,
                assignedMaster,
                assignCount,
                "assigned courses",
                () -> row -> TableFilter.matchesKeyword(row, assignSearch.getText(),
                        "course_name", "description", "schedule", "department")
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", assignAvail.getValue())
        );

        Runnable applyAssignFilter = () -> updateFilter(assignedFiltered, assignedTable, assignedMaster, assignCount, "assigned courses",
                row -> TableFilter.matchesKeyword(row, assignSearch.getText(),
                        "course_name", "description", "schedule", "department")
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", assignAvail.getValue()));

        assignSearch.textProperty().addListener((o, a, b) -> applyAssignFilter.run());
        assignAvail.setOnAction(e -> applyAssignFilter.run());
        assignClear.setOnAction(e -> {
            assignSearch.clear();
            assignAvail.setValue(TableFilter.ALL);
            applyAssignFilter.run();
        });

        av.getChildren().addAll(
                filterBar(assignSearch, assignAvail, assignClear),
                actionRow(assignCount, refreshAssigned, openRosterBtn),
                assignedTable
        );
        assignedTab.setContent(av);

        // --- Class List & Grades ---
        VBox cv = page("Class list & grades", "Filter enrolled students and record grades or remarks.");
        ComboBox<Map<String, Object>> picker = new ComboBox<>();
        picker.setPromptText("Select assigned course");
        picker.setPrefWidth(260);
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

        TextField rosterSearch = searchField("Search student name, email, department, or year");
        ComboBox<String> rosterDept = filterBox("Department", List.of(TableFilter.ALL));
        ComboBox<String> rosterGradeStatus = filterBox("Grade status", List.of(TableFilter.ALL, TableFilter.GRADED_ONLY, TableFilter.PENDING_ONLY));
        Button rosterClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Label rosterCount = resultCountLabel();

        TableView<Map<String, Object>> rosterTable = table(
                new String[]{"full_name", "email", "department", "academic_year", "grade", "remarks", "enrollment_id"},
                new String[]{"Student", "Email", "Department", "Year", "Grade", "Remarks", "Enrollment"}
        );
        ObservableList<Map<String, Object>> rosterMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> rosterFiltered = bindFilterable(
                rosterTable,
                rosterMaster,
                rosterCount,
                "students",
                () -> row -> TableFilter.matchesKeyword(row, rosterSearch.getText(),
                        "full_name", "email", "department", "academic_year", "grade", "remarks")
                        && TableFilter.matchesExactOrAll(row, "department", rosterDept.getValue())
                        && TableFilter.matchesGradeStatus(row, "grade", rosterGradeStatus.getValue())
        );

        Runnable applyRosterFilter = () -> updateFilter(rosterFiltered, rosterTable, rosterMaster, rosterCount, "students",
                row -> TableFilter.matchesKeyword(row, rosterSearch.getText(),
                        "full_name", "email", "department", "academic_year", "grade", "remarks")
                        && TableFilter.matchesExactOrAll(row, "department", rosterDept.getValue())
                        && TableFilter.matchesGradeStatus(row, "grade", rosterGradeStatus.getValue()));

        rosterSearch.textProperty().addListener((o, a, b) -> applyRosterFilter.run());
        rosterDept.setOnAction(e -> applyRosterFilter.run());
        rosterGradeStatus.setOnAction(e -> applyRosterFilter.run());
        rosterClear.setOnAction(e -> {
            rosterSearch.clear();
            rosterDept.setValue(TableFilter.ALL);
            rosterGradeStatus.setValue(TableFilter.ALL);
            applyRosterFilter.run();
        });

        ComboBox<String> gradeBox = new ComboBox<>(FXCollections.observableArrayList(
                "A+", "A", "A-", "B+", "B", "B-", "C+", "C", "C-", "D+", "D", "F", "P", "NP"
        ));
        gradeBox.setEditable(true);
        gradeBox.setPromptText("Grade (e.g. A, B+)");
        gradeBox.setPrefWidth(155);
        TextField remarksField = field("Remarks");
        HBox.setHgrow(remarksField, Priority.ALWAYS);
        Button saveGradeBtn = button("Save grade", "primary-button", UiIcons.grades("#ffffff"));
        Label selectedTargetLabel = new Label("Select a course and a student row to assign a grade.");
        selectedTargetLabel.getStyleClass().add("audit-actor");
        HBox gradeInputs = new HBox(10, gradeBox, remarksField, saveGradeBtn);
        gradeInputs.setAlignment(Pos.CENTER_LEFT);
        VBox gradeBar = new VBox(6, selectedTargetLabel, gradeInputs);
        gradeBar.getStyleClass().add("filter-bar");

        cv.getChildren().addAll(
                filterBar(picker, rosterSearch, rosterDept, rosterGradeStatus, rosterClear),
                actionRow(rosterCount),
                rosterTable,
                gradeBar
        );
        classesTab.setContent(cv);

        Runnable loadRoster = () -> {
            if (picker.getValue() == null) {
                return;
            }
            String courseTitle = str(picker.getValue(), "course_name");
            selectedTargetLabel.setText("Course: " + courseTitle + "  —  Select a student row to assign a grade.");
            gradeBox.setValue(null);
            gradeBox.getEditor().clear();
            remarksField.clear();
            async(ActionType.GET_CLASS_LIST, Map.of("courseId", num(picker.getValue(), "course_id")), v -> {
                List<Map<String, Object>> rows = castList(v);
                rosterMaster.setAll(rows);
                refreshOptions(rosterDept, TableFilter.distinctOptions(rows, "department", false));
                applyRosterFilter.run();
            }, this::error);
        };

        Runnable loadAssigned = () -> async(ActionType.GET_ASSIGNED_COURSES, Map.of(), v -> {
            List<Map<String, Object>> rows = castList(v);
            assignedMaster.setAll(rows);
            picker.setItems(FXCollections.observableArrayList(rows));
            applyAssignFilter.run();
            if (picker.getValue() == null && !rows.isEmpty()) {
                picker.getSelectionModel().selectFirst();
                loadRoster.run();
            }
        }, this::error);

        refreshAssigned.setOnAction(e -> loadAssigned.run());
        loadAssigned.run();

        openRosterBtn.setOnAction(e -> {
            var selected = assignedTable.getSelectionModel().getSelectedItem();
            if (selected == null) {
                info("Select an assigned course first.");
                return;
            }
            picker.setValue(selected);
            loadRoster.run();
            tabs.getSelectionModel().select(classesTab);
        });

        picker.setOnAction(e -> loadRoster.run());
        rosterTable.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, newRow) -> {
            if (newRow != null && picker.getValue() != null) {
                String courseTitle = str(picker.getValue(), "course_name");
                selectedTargetLabel.setText("Course: " + courseTitle + "  |  Student: " + str(newRow, "full_name")
                        + " (Enrollment #" + num(newRow, "enrollment_id") + ")");
                String g = str(newRow, "grade");
                gradeBox.setValue(g.isBlank() ? null : g);
                gradeBox.getEditor().setText(g);
                remarksField.setText(str(newRow, "remarks"));
            }
        });

        saveGradeBtn.setOnAction(e -> {
            var row = rosterTable.getSelectionModel().getSelectedItem();
            if (row == null || picker.getValue() == null) {
                error("Select a course and student row first.");
                return;
            }
            String enteredGrade = gradeBox.isEditable()
                    ? gradeBox.getEditor().getText()
                    : gradeBox.getValue();
            String trimmedGrade = enteredGrade == null ? "" : enteredGrade.trim();
            if (trimmedGrade.isBlank() || trimmedGrade.length() > 5) {
                error("Choose or enter a grade of 1–5 characters.");
                return;
            }
            async(
                    ActionType.UPDATE_GRADE,
                    Map.of(
                            "enrollmentId", num(row, "enrollment_id"),
                            "grade", trimmedGrade,
                            "remarks", remarksField.getText().trim()
                    ),
                    v -> {
                        info("Grade saved for " + str(row, "full_name") + " in " + str(picker.getValue(), "course_name") + ".");
                        loadRoster.run();
                    },
                    this::error
            );
        });

        tabs.getTabs().addAll(assignedTab, classesTab, reportsTab, buildChatTab(), buildNotificationsTab("INSTRUCTOR"));
    }

    // Build Admin dashboard tabs (people + live sessions, courses, reports, audit log, notifications)
    private void adminTabs() {
        Tab usersTab = tab("People");
        Tab coursesTab = tab("Courses");
        Tab reportsTab = buildReportsTab(
                "Administrative reports",
                "Generate, filter, and export official university-wide PDF and CSV reports.",
                List.of(
                        new ReportOption("ADMIN_ENROLLMENT_SUMMARY", "Enrollment & Capacity Summary"),
                        new ReportOption("ADMIN_USER_DIRECTORY", "Students & Instructors Directory"),
                        new ReportOption("ADMIN_COURSE_CATALOG", "Course Catalog & Assignments")
                )
        );

        // --- People ---
        VBox uv = page("People", "Search and manage student and instructor accounts.");
        TextField userSearch = searchField("Search name, username, email, department, or year");
        ComboBox<String> userRole = filterBox("Role", List.of(TableFilter.ALL, "STUDENT", "INSTRUCTOR"));
        ComboBox<String> userDept = filterBox("Department", List.of(TableFilter.ALL));
        Button userClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button addUserBtn = button("Add account", "primary-button", UiIcons.plus("#ffffff"));
        Button editUserBtn = button("Edit selected", "quiet-button", UiIcons.edit("#2d5547"));
        Button delUserBtn = button("Delete selected", "danger-button", UiIcons.trash("#8f352f"));
        Button refreshUsersBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Label userCount = resultCountLabel();

        TableView<Map<String, Object>> userTable = table(
                new String[]{"user_id", "full_name", "username", "email", "role", "department", "academic_year"},
                new String[]{"ID", "Full name", "Username", "Email", "Role", "Department", "Year"}
        );
        ObservableList<Map<String, Object>> userMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> userFiltered = bindFilterable(
                userTable,
                userMaster,
                userCount,
                "accounts",
                () -> row -> TableFilter.matchesKeyword(row, userSearch.getText(),
                        "full_name", "username", "email", "department", "academic_year")
                        && TableFilter.matchesExactOrAll(row, "role", userRole.getValue())
                        && TableFilter.matchesExactOrAll(row, "department", userDept.getValue())
        );

        Runnable applyUserFilter = () -> updateFilter(userFiltered, userTable, userMaster, userCount, "accounts",
                row -> TableFilter.matchesKeyword(row, userSearch.getText(),
                        "full_name", "username", "email", "department", "academic_year")
                        && TableFilter.matchesExactOrAll(row, "role", userRole.getValue())
                        && TableFilter.matchesExactOrAll(row, "department", userDept.getValue()));

        userSearch.textProperty().addListener((o, a, b) -> applyUserFilter.run());
        userRole.setOnAction(e -> applyUserFilter.run());
        userDept.setOnAction(e -> applyUserFilter.run());
        userClear.setOnAction(e -> {
            userSearch.clear();
            userRole.setValue(TableFilter.ALL);
            userDept.setValue(TableFilter.ALL);
            applyUserFilter.run();
        });

        Runnable loadUsers = () -> async(ActionType.MANAGE_USER, Map.of("operation", "LIST_USERS"), v -> {
            List<Map<String, Object>> rows = castList(v);
            userMaster.setAll(rows);
            refreshOptions(userDept, TableFilter.distinctOptions(rows, "department", false));
            applyUserFilter.run();
        }, this::error);

        userTable.setPrefHeight(250);

        Label connectedTitle = new Label("Currently connected users", UiIcons.activity("#2d5547"));
        connectedTitle.setGraphicTextGap(8);
        connectedTitle.getStyleClass().add("section-title");
        Label connectedCount = resultCountLabel();
        Button refreshConnectedBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        TableView<Map<String, Object>> connectedTable = table(
                new String[]{"username", "full_name", "role", "connected_at", "active_connections", "status"},
                new String[]{"Username", "Full name", "Role", "Connected at", "Sessions", "Status"}
        );
        connectedTable.setPrefHeight(190);
        connectedTable.setPlaceholder(new Label("No users are currently connected."));

        Runnable loadConnected = () -> async(ActionType.GET_CONNECTED_USERS, Map.of(), v -> {
            List<Map<String, Object>> rows = castList(v);
            connectedTable.setItems(FXCollections.observableArrayList(rows));
            connectedCount.setText(rows.size() + " active " + (rows.size() == 1 ? "user" : "users"));
        }, this::error);

        refreshConnectedBtn.setOnAction(e -> loadConnected.run());
        loadConnected.run();

        stopConnectedUsersPoller();
        connectedUsersPoller = new Timeline(new KeyFrame(Duration.seconds(10), e -> {
            if (connection != null && user != null) {
                loadConnected.run();
            }
        }));
        connectedUsersPoller.setCycleCount(Timeline.INDEFINITE);
        connectedUsersPoller.play();

        uv.getChildren().addAll(
                filterBar(userSearch, userRole, userDept, userClear),
                actionRow(userCount, refreshUsersBtn, addUserBtn, editUserBtn, delUserBtn),
                userTable,
                actionRow(connectedCount, connectedTitle, refreshConnectedBtn),
                connectedTable
        );
        usersTab.setContent(uv);

        loadUsers.run();
        refreshUsersBtn.setOnAction(e -> loadUsers.run());
        addUserBtn.setOnAction(e -> userDialog(null, loadUsers));
        editUserBtn.setOnAction(e -> {
            var row = userTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select an account first.");
                return;
            }
            userDialog(row, loadUsers);
        });
        delUserBtn.setOnAction(e -> {
            var row = userTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select an account first.");
                return;
            }
            confirm("Delete this account?", () -> async(
                    ActionType.MANAGE_USER,
                    Map.of("operation", "DELETE", "userId", num(row, "user_id"), "role", str(row, "role")),
                    v -> {
                        loadUsers.run();
                        info("Account deleted.");
                    },
                    this::error
            ));
        });

        // --- Courses ---
        VBox cv = page("Course catalog", "Filter courses and manage capacity, schedule, and instructor assignments.");
        TextField courseSearch = searchField("Search course, description, schedule, instructor, or department");
        ComboBox<String> courseDept = filterBox("Department", List.of(TableFilter.ALL));
        ComboBox<String> courseInstructor = filterBox("Instructor", List.of(TableFilter.ALL));
        ComboBox<String> courseAvail = filterBox("Availability", List.of(TableFilter.ALL, TableFilter.AVAILABLE_ONLY, TableFilter.FULL_ONLY));
        Button courseClear = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button addCourseBtn = button("Add course", "primary-button", UiIcons.plus("#ffffff"));
        Button editCourseBtn = button("Edit selected", "quiet-button", UiIcons.edit("#2d5547"));
        Button delCourseBtn = button("Delete selected", "danger-button", UiIcons.trash("#8f352f"));
        Button refreshCoursesBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Label courseCount = resultCountLabel();

        TableView<Map<String, Object>> courseTable = table(
                new String[]{"course_id", "course_name", "description", "schedule", "capacity", "enrolled_count", "instructor_name"},
                new String[]{"ID", "Course", "Description", "Schedule", "Capacity", "Enrolled", "Instructor"}
        );
        ObservableList<Map<String, Object>> courseMaster = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> courseFiltered = bindFilterable(
                courseTable,
                courseMaster,
                courseCount,
                "courses",
                () -> row -> TableFilter.matchesKeyword(row, courseSearch.getText(),
                        "course_name", "description", "schedule", "instructor_name", "department")
                        && TableFilter.matchesExactOrAll(row, "department", courseDept.getValue())
                        && TableFilter.matchesExactOrAll(row, "instructor_name", courseInstructor.getValue())
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", courseAvail.getValue())
        );

        Runnable applyCourseFilter = () -> updateFilter(courseFiltered, courseTable, courseMaster, courseCount, "courses",
                row -> TableFilter.matchesKeyword(row, courseSearch.getText(),
                        "course_name", "description", "schedule", "instructor_name", "department")
                        && TableFilter.matchesExactOrAll(row, "department", courseDept.getValue())
                        && TableFilter.matchesExactOrAll(row, "instructor_name", courseInstructor.getValue())
                        && TableFilter.matchesAvailability(row, "seats_available", "capacity", "enrolled_count", courseAvail.getValue()));

        courseSearch.textProperty().addListener((o, a, b) -> applyCourseFilter.run());
        courseDept.setOnAction(e -> applyCourseFilter.run());
        courseInstructor.setOnAction(e -> applyCourseFilter.run());
        courseAvail.setOnAction(e -> applyCourseFilter.run());
        courseClear.setOnAction(e -> {
            courseSearch.clear();
            courseDept.setValue(TableFilter.ALL);
            courseInstructor.setValue(TableFilter.ALL);
            courseAvail.setValue(TableFilter.ALL);
            applyCourseFilter.run();
        });

        Runnable loadCourses = () -> async(ActionType.GET_COURSES, Map.of(), v -> {
            List<Map<String, Object>> rows = castList(v);
            courseMaster.setAll(rows);
            refreshOptions(courseDept, TableFilter.distinctOptions(rows, "department", false));
            refreshOptions(courseInstructor, TableFilter.distinctOptions(rows, "instructor_name", true));
            applyCourseFilter.run();
        }, this::error);

        cv.getChildren().addAll(
                filterBar(courseSearch, courseDept, courseInstructor, courseAvail, courseClear),
                actionRow(courseCount, refreshCoursesBtn, addCourseBtn, editCourseBtn, delCourseBtn),
                courseTable
        );
        coursesTab.setContent(cv);

        loadCourses.run();
        refreshCoursesBtn.setOnAction(e -> loadCourses.run());
        addCourseBtn.setOnAction(e -> courseDialog(null, loadCourses));
        editCourseBtn.setOnAction(e -> {
            var row = courseTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select a course first.");
                return;
            }
            courseDialog(row, loadCourses);
        });
        delCourseBtn.setOnAction(e -> {
            var row = courseTable.getSelectionModel().getSelectedItem();
            if (row == null) {
                info("Select a course first.");
                return;
            }
            confirm("Delete this course and its enrollment records?", () -> async(
                    ActionType.DELETE_COURSE,
                    Map.of("courseId", num(row, "course_id")),
                    v -> {
                        loadCourses.run();
                        info("Course deleted.");
                    },
                    this::error
            ));
        });

        tabs.getTabs().addAll(usersTab, coursesTab, reportsTab, buildAuditLogTab(), buildNotificationsTab("ADMIN"));
    }

    // Build Student-Instructor private chat tab with conversation list and live message thread
    private Tab buildChatTab() {
        Tab tab = tab("Chat");
        VBox root = page("Messages", "Private messaging with instructors and students from your active courses.");

        ListView<Map<String, Object>> convList = new ListView<>();
        convList.getStyleClass().add("chat-list");
        convList.setPlaceholder(new Label("No eligible course contacts yet."));
        VBox.setVgrow(convList, Priority.ALWAYS);

        Button refreshConvsBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Label convTitle = new Label("Conversations");
        convTitle.getStyleClass().add("audit-target");
        Region convSpacer = new Region();
        HBox.setHgrow(convSpacer, Priority.ALWAYS);
        HBox convTop = new HBox(8, convTitle, convSpacer, refreshConvsBtn);
        convTop.setAlignment(Pos.CENTER_LEFT);
        convTop.setPadding(new Insets(12, 12, 8, 12));

        VBox leftPane = new VBox(4, convTop, convList);
        leftPane.setPrefWidth(320);
        leftPane.setMinWidth(260);
        leftPane.getStyleClass().add("chat-sidebar");

        Label peerTitle = new Label("Select a conversation");
        peerTitle.getStyleClass().add("audit-target");
        Label peerCourses = new Label("Choose a contact from the left to view or send messages.");
        peerCourses.getStyleClass().add("audit-actor");
        peerCourses.setWrapText(true);
        Button loadOlderBtn = button("Load older", "quiet-button", null);
        loadOlderBtn.setVisible(false);
        loadOlderBtn.setManaged(false);
        Region headSpacer = new Region();
        HBox.setHgrow(headSpacer, Priority.ALWAYS);
        HBox threadHeader = new HBox(10, new VBox(2, peerTitle, peerCourses), headSpacer, loadOlderBtn);
        threadHeader.setAlignment(Pos.CENTER_LEFT);
        threadHeader.setPadding(new Insets(12, 16, 10, 16));

        VBox messageBox = new VBox(8);
        messageBox.setPadding(new Insets(12, 16, 12, 16));
        ScrollPane msgScroll = new ScrollPane(messageBox);
        msgScroll.setFitToWidth(true);
        msgScroll.getStyleClass().add("audit-timeline-scroll");
        VBox.setVgrow(msgScroll, Priority.ALWAYS);

        TextField input = field("Type a message (max 2000 characters)...");
        input.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(input, Priority.ALWAYS);
        Button sendBtn = button("Send", "primary-button", UiIcons.send("#ffffff"));
        input.setDisable(true);
        sendBtn.setDisable(true);

        HBox composer = new HBox(10, input, sendBtn);
        composer.setAlignment(Pos.CENTER_LEFT);
        composer.setPadding(new Insets(10, 16, 12, 16));

        VBox rightPane = new VBox(threadHeader, new Separator(), msgScroll, new Separator(), composer);
        HBox.setHgrow(rightPane, Priority.ALWAYS);

        HBox split = new HBox(leftPane, rightPane);
        split.getStyleClass().add("chat-pane");
        VBox.setVgrow(split, Priority.ALWAYS);

        final AtomicInteger activePeerId = new AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicLong activeConvId = new java.util.concurrent.atomic.AtomicLong(0);
        final AtomicInteger msgLimit = new AtomicInteger(30);
        final AtomicBoolean updatingList = new AtomicBoolean(false);
        final int myUserId = num(user, "user_id");

        convList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Map<String, Object> item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label name = new Label(str(item, "peer_name"));
                name.getStyleClass().add("audit-target");
                Label roleLbl = new Label(str(item, "peer_role"));
                roleLbl.getStyleClass().addAll("audit-pill", "audit-pill-entity");
                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                HBox top = new HBox(6, name, roleLbl, sp);
                int unread = num(item, "unread_count");
                if (unread > 0) {
                    Label badge = new Label(String.valueOf(unread));
                    badge.getStyleClass().add("chat-unread-pill");
                    top.getChildren().add(badge);
                }
                top.setAlignment(Pos.CENTER_LEFT);

                Label coursesLbl = new Label(str(item, "shared_courses"));
                coursesLbl.getStyleClass().add("audit-actor");
                String preview = str(item, "last_message");
                String time = str(item, "last_sent_at");
                Label lastLbl = new Label(preview.isBlank() ? "No messages yet" : preview);
                lastLbl.getStyleClass().add("audit-desc");
                Label timeLbl = new Label(time);
                timeLbl.getStyleClass().add("audit-time");
                HBox bottom = new HBox(6, lastLbl, new Region(), timeLbl);
                HBox.setHgrow(bottom.getChildren().get(1), Priority.ALWAYS);
                bottom.setAlignment(Pos.CENTER_LEFT);

                VBox cellBox = new VBox(3, top, coursesLbl, bottom);
                setGraphic(cellBox);
                setText(null);
            }
        });

        Runnable renderEmptyThread = () -> {
            messageBox.getChildren().clear();
            Label emptyLbl = new Label("No messages yet. Say hello below!");
            emptyLbl.getStyleClass().add("audit-actor");
            messageBox.getChildren().add(emptyLbl);
        };

        Runnable loadMessages = () -> {
            int peerId = activePeerId.get();
            long convId = activeConvId.get();
            if (peerId < 1 && convId < 1) {
                return;
            }
            Map<String, Object> req = new HashMap<>();
            req.put("conversationId", convId);
            req.put("peerUserId", peerId);
            req.put("limit", msgLimit.get());
            req.put("offset", 0);
            async(ActionType.GET_CHAT_MESSAGES, req, v -> {
                Map<String, Object> payload = cast(v);
                long resolvedConvId = payload.get("conversationId") instanceof Number n ? n.longValue() : 0L;
                activeConvId.set(resolvedConvId);
                boolean hasMore = Boolean.TRUE.equals(payload.get("hasMore"));
                loadOlderBtn.setVisible(hasMore);
                loadOlderBtn.setManaged(hasMore);

                List<Map<String, Object>> items = castList(payload.get("items"));
                messageBox.getChildren().clear();
                if (items.isEmpty()) {
                    renderEmptyThread.run();
                } else {
                    for (Map<String, Object> m : items) {
                        boolean mine = num(m, "sender_user_id") == myUserId;
                        Label body = new Label(str(m, "content"));
                        body.setWrapText(true);
                        body.setMaxWidth(480);

                        String metaText = str(m, "sent_at");
                        if (mine) {
                            metaText += Boolean.TRUE.equals(m.get("is_read")) ? "  •  Read" : "  •  Sent";
                        }
                        Label meta = new Label(metaText);
                        meta.getStyleClass().add(mine ? "chat-bubble-sent-meta" : "chat-bubble-recv-meta");

                        VBox bubble = new VBox(4, body, meta);
                        bubble.getStyleClass().add(mine ? "chat-bubble-sent" : "chat-bubble-recv");

                        HBox row = new HBox(bubble);
                        row.setAlignment(mine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
                        messageBox.getChildren().add(row);
                    }
                    Platform.runLater(() -> msgScroll.setVvalue(1.0));
                }
            }, this::error);
        };

        Runnable loadConversations = () -> async(ActionType.GET_CHAT_CONVERSATIONS, Map.of(), v -> {
            Map<String, Object> payload = cast(v);
            List<Map<String, Object>> convs = castList(payload.get("conversations"));
            updatingList.set(true);
            try {
                int selectedPeer = activePeerId.get();
                convList.setItems(FXCollections.observableArrayList(convs));
                if (selectedPeer > 0) {
                    for (int i = 0; i < convs.size(); i++) {
                        if (num(convs.get(i), "peer_user_id") == selectedPeer) {
                            convList.getSelectionModel().select(i);
                            break;
                        }
                    }
                }
            } finally {
                updatingList.set(false);
            }
        }, this::error);

        convList.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, sel) -> {
            if (updatingList.get() || sel == null) {
                return;
            }
            activePeerId.set(num(sel, "peer_user_id"));
            long cid = sel.get("conversation_id") instanceof Number n ? n.longValue() : 0L;
            activeConvId.set(cid);
            msgLimit.set(30);
            peerTitle.setText(str(sel, "peer_name") + " (" + str(sel, "peer_role") + ")");
            peerCourses.setText("Courses: " + str(sel, "shared_courses"));
            input.setDisable(false);
            sendBtn.setDisable(false);
            loadMessages.run();
            loadConversations.run();
        });

        Runnable sendAction = () -> {
            String text = input.getText();
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            sendBtn.setDisable(true);
            Map<String, Object> req = new HashMap<>();
            req.put("conversationId", activeConvId.get());
            req.put("peerUserId", activePeerId.get());
            req.put("content", text);
            async(ActionType.SEND_CHAT_MESSAGE, req, v -> {
                input.clear();
                sendBtn.setDisable(false);
                Map<String, Object> sent = cast(v);
                if (sent.get("conversation_id") instanceof Number n) {
                    activeConvId.set(n.longValue());
                }
                loadMessages.run();
                loadConversations.run();
            }, err -> {
                sendBtn.setDisable(false);
                error(err);
            });
        };

        sendBtn.setOnAction(e -> sendAction.run());
        input.setOnAction(e -> sendAction.run());
        refreshConvsBtn.setOnAction(e -> {
            loadConversations.run();
            if (activePeerId.get() > 0) {
                loadMessages.run();
            }
        });
        loadOlderBtn.setOnAction(e -> {
            msgLimit.addAndGet(30);
            loadMessages.run();
        });

        if (chatPoller != null) {
            chatPoller.stop();
        }
        chatPoller = new Timeline(new KeyFrame(Duration.seconds(5), e -> {
            if (connection != null && user != null && tabs != null && tabs.getSelectionModel().getSelectedItem() == tab) {
                loadConversations.run();
                if (activePeerId.get() > 0) {
                    loadMessages.run();
                }
            }
        }));
        chatPoller.setCycleCount(Timeline.INDEFINITE);
        chatPoller.play();

        root.getChildren().add(split);
        tab.setContent(root);
        loadConversations.run();
        return tab;
    }

    // Build role-aware notifications feed with unread filtering and quick navigation
    private Tab buildNotificationsTab(String role) {
        Tab tab = tab("Notifications");
        VBox root = page("Notifications", "Updates when grades are published, course details change, or messages arrive.");

        Label countLabel = resultCountLabel();
        Button markAllBtn = button("Mark all as read", "quiet-button", UiIcons.grades("#2d5547"));
        Button refreshBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));

        VBox listBox = new VBox(10);
        listBox.setPadding(new Insets(4, 2, 12, 2));

        Button loadMoreBtn = button("Load older notifications", "quiet-button", null);
        loadMoreBtn.setVisible(false);
        loadMoreBtn.setManaged(false);
        HBox footerRow = new HBox(loadMoreBtn);
        footerRow.setAlignment(Pos.CENTER);
        footerRow.setPadding(new Insets(8, 0, 4, 0));

        ScrollPane scroll = new ScrollPane(new VBox(8, listBox, footerRow));
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("audit-timeline-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        final int pageSize = 25;
        final AtomicInteger offset = new AtomicInteger(0);
        final AtomicInteger shown = new AtomicInteger(0);

        final Runnable[] reloadRef = new Runnable[1];
        java.util.function.Consumer<Boolean> loadNotifs = append -> {
            if (!append) {
                offset.set(0);
            }
            async(ActionType.GET_NOTIFICATIONS, Map.of("limit", pageSize, "offset", offset.get()), v -> {
                Map<String, Object> payload = cast(v);
                List<Map<String, Object>> items = castList(payload.get("items"));
                long total = payload.get("total") instanceof Number n ? n.longValue() : items.size();
                int unread = num(payload, "unreadCount");
                boolean hasMore = Boolean.TRUE.equals(payload.get("hasMore"));

                if (notifNavBtn != null) {
                    notifNavBtn.setText(unread > 0 ? "Notifications (" + unread + ")" : "Notifications");
                }
                markAllBtn.setDisable(unread == 0);

                if (!append) {
                    listBox.getChildren().clear();
                    shown.set(0);
                }

                if (items.isEmpty() && shown.get() == 0) {
                    VBox emptyBox = new VBox(6);
                    emptyBox.getStyleClass().add("audit-empty");
                    Label emptyTitle = new Label("You are all caught up");
                    emptyTitle.getStyleClass().add("audit-target");
                    Label emptySub = new Label("Grade publications, course updates, and message alerts will appear here.");
                    emptySub.getStyleClass().add("audit-actor");
                    emptyBox.getChildren().addAll(emptyTitle, emptySub);
                    listBox.getChildren().add(emptyBox);
                } else {
                    for (Map<String, Object> item : items) {
                        listBox.getChildren().add(notificationCard(item, role, reloadRef[0]));
                    }
                    shown.addAndGet(items.size());
                }

                offset.set(shown.get());
                countLabel.setText("Showing " + shown.get() + " of " + total + " notifications (" + unread + " unread)");
                loadMoreBtn.setVisible(hasMore);
                loadMoreBtn.setManaged(hasMore);
            }, this::error);
        };
        reloadRef[0] = () -> loadNotifs.accept(false);

        refreshBtn.setOnAction(e -> loadNotifs.accept(false));
        loadMoreBtn.setOnAction(e -> loadNotifs.accept(true));
        markAllBtn.setOnAction(e -> async(ActionType.MARK_ALL_NOTIFICATIONS_READ, Map.of(), v -> loadNotifs.accept(false), this::error));

        tab.setOnSelectionChanged(e -> {
            if (tab.isSelected()) {
                loadNotifs.accept(false);
            }
        });

        root.getChildren().addAll(actionRow(countLabel, markAllBtn, refreshBtn), scroll);
        tab.setContent(root);
        loadNotifs.accept(false);
        return tab;
    }

    private HBox notificationCard(Map<String, Object> item, String role, Runnable reload) {
        String type = str(item, "notification_type");
        boolean isRead = Boolean.TRUE.equals(item.get("is_read"));
        long notifId = item.get("notification_id") instanceof Number n ? n.longValue() : 0L;

        Node icon;
        String pillText;
        String pillStyle;
        switch (type) {
            case "GRADE_PUBLISHED" -> {
                icon = UiIcons.grades("#1e6b43");
                pillText = "GRADE";
                pillStyle = "audit-pill-create";
            }
            case "CHAT_MESSAGE" -> {
                icon = UiIcons.chat("#1d4ed8");
                pillText = "CHAT";
                pillStyle = "audit-pill-update";
            }
            default -> {
                icon = UiIcons.courses("#355e50");
                pillText = "COURSE";
                pillStyle = "audit-pill-entity";
            }
        }

        StackPane badge = new StackPane(icon);
        badge.getStyleClass().addAll("audit-badge", "audit-badge-create");

        Label typePill = new Label(pillText);
        typePill.getStyleClass().addAll("audit-pill", pillStyle);
        Label titleLbl = new Label(str(item, "title"));
        titleLbl.getStyleClass().add("audit-target");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label timeLbl = new Label(str(item, "created_at"));
        timeLbl.getStyleClass().add("audit-time");

        HBox top = new HBox(8, typePill, titleLbl);
        if (!isRead) {
            Label newPill = new Label("NEW");
            newPill.getStyleClass().add("chat-unread-pill");
            top.getChildren().add(newPill);
        }
        top.getChildren().addAll(spacer, timeLbl);
        top.setAlignment(Pos.CENTER_LEFT);

        Label descLbl = new Label(str(item, "description"));
        descLbl.getStyleClass().add("audit-desc");
        descLbl.setMaxWidth(Double.MAX_VALUE);

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER_LEFT);
        if (!isRead && notifId > 0) {
            Button markBtn = button("Mark read", "quiet-button", null);
            markBtn.setOnAction(e -> async(ActionType.MARK_NOTIFICATION_READ, Map.of("notificationId", notifId), v -> reload.run(), this::error));
            actions.getChildren().add(markBtn);
        }
        String navTarget = switch (type) {
            case "GRADE_PUBLISHED" -> "STUDENT".equals(role) ? "Grades" : null;
            case "CHAT_MESSAGE" -> "Chat";
            default -> "STUDENT".equals(role) ? "My courses" : "INSTRUCTOR".equals(role) ? "Assigned courses" : "Courses";
        };
        if (navTarget != null) {
            Button goBtn = button("Open " + navTarget, "quiet-button", null);
            goBtn.setOnAction(e -> {
                if (!isRead && notifId > 0) {
                    async(ActionType.MARK_NOTIFICATION_READ, Map.of("notificationId", notifId), v -> reload.run(), this::error);
                }
                selectTabByPrefix(navTarget);
            });
            actions.getChildren().add(goBtn);
        }

        VBox content = new VBox(5, top, descLbl, actions);
        HBox.setHgrow(content, Priority.ALWAYS);

        HBox card = new HBox(12, badge, content);
        card.setAlignment(Pos.TOP_LEFT);
        card.getStyleClass().add(isRead ? "notif-card-read" : "notif-card-unread");
        return card;
    }

    private void selectTabByPrefix(String titlePrefix) {
        if (tabs == null || titlePrefix == null) {
            return;
        }
        for (Tab t : tabs.getTabs()) {
            if (t.getText() != null && t.getText().startsWith(titlePrefix)) {
                tabs.getSelectionModel().select(t);
                return;
            }
        }
    }

    // Build Admin-only chronological audit timeline with filters and pagination
    private Tab buildAuditLogTab() {
        Tab tab = tab("Audit Log");
        VBox av = page("Audit Log", "Chronological timeline of administrative actions across all administrators.");

        TextField search = searchField("Search admin, target, or details...");
        ComboBox<String> adminBox = filterBox("Administrator", List.of(TableFilter.ALL));
        ComboBox<String> actionBox = filterBox("Action", List.of(TableFilter.ALL, "CREATE", "UPDATE", "DELETE"));
        ComboBox<String> entityBox = filterBox("Entity", List.of(TableFilter.ALL, "USER", "COURSE", "ENROLLMENT", "GRADE"));
        DatePicker fromPicker = new DatePicker();
        fromPicker.setPromptText("From date");
        fromPicker.setPrefWidth(135);
        DatePicker toPicker = new DatePicker();
        toPicker.setPromptText("To date");
        toPicker.setPrefWidth(135);
        Button clearBtn = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button refreshBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Label countLabel = resultCountLabel();

        VBox timelineItems = new VBox(10);
        timelineItems.setPadding(new Insets(4, 2, 12, 2));

        Button loadMoreBtn = button("Load older events", "quiet-button", null);
        loadMoreBtn.setVisible(false);
        loadMoreBtn.setManaged(false);
        HBox footerRow = new HBox(loadMoreBtn);
        footerRow.setAlignment(Pos.CENTER);
        footerRow.setPadding(new Insets(8, 0, 4, 0));

        VBox timelineContainer = new VBox(8, timelineItems, footerRow);
        ScrollPane scroll = new ScrollPane(timelineContainer);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("audit-timeline-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        final int pageSize = 25;
        final AtomicInteger offset = new AtomicInteger(0);
        final AtomicInteger shownCount = new AtomicInteger(0);
        final AtomicBoolean updatingAdmins = new AtomicBoolean(false);

        java.util.function.Consumer<Boolean> loadAudit = append -> {
            if (!append) {
                offset.set(0);
            }
            Map<String, Object> req = new HashMap<>();
            req.put("limit", pageSize);
            req.put("offset", offset.get());
            req.put("keyword", search.getText());
            req.put("adminUsername", adminBox.getValue());
            req.put("actionType", actionBox.getValue());
            req.put("entityType", entityBox.getValue());
            if (fromPicker.getValue() != null) {
                req.put("fromDate", fromPicker.getValue().toString());
            }
            if (toPicker.getValue() != null) {
                req.put("toDate", toPicker.getValue().toString());
            }

            async(ActionType.GET_AUDIT_LOGS, req, v -> {
                Map<String, Object> payload = cast(v);
                List<Map<String, Object>> items = castList(payload.get("items"));
                long total = payload.get("total") instanceof Number n ? n.longValue() : items.size();
                boolean hasMore = Boolean.TRUE.equals(payload.get("hasMore"));

                List<Map<String, Object>> admins = castList(payload.get("admins"));
                List<String> adminOptions = new ArrayList<>();
                adminOptions.add(TableFilter.ALL);
                for (Map<String, Object> a : admins) {
                    String uname = str(a, "admin_username");
                    if (!uname.isBlank()) {
                        adminOptions.add(uname);
                    }
                }
                updatingAdmins.set(true);
                try {
                    refreshOptions(adminBox, adminOptions);
                } finally {
                    updatingAdmins.set(false);
                }

                if (!append) {
                    timelineItems.getChildren().clear();
                    shownCount.set(0);
                }

                if (items.isEmpty() && shownCount.get() == 0) {
                    VBox emptyBox = new VBox(6);
                    emptyBox.getStyleClass().add("audit-empty");
                    Label emptyTitle = new Label("No administrative audit events found");
                    emptyTitle.getStyleClass().add("audit-target");
                    Label emptySub = new Label("Administrative creations, updates, and deletions will appear here chronologically.");
                    emptySub.getStyleClass().add("audit-actor");
                    emptyBox.getChildren().addAll(emptyTitle, emptySub);
                    timelineItems.getChildren().add(emptyBox);
                } else {
                    for (Map<String, Object> item : items) {
                        timelineItems.getChildren().add(auditCard(item));
                    }
                    shownCount.addAndGet(items.size());
                }

                offset.set(shownCount.get());
                countLabel.setText("Showing " + shownCount.get() + " of " + total + " events");
                loadMoreBtn.setVisible(hasMore);
                loadMoreBtn.setManaged(hasMore);
            }, this::error);
        };

        search.textProperty().addListener((o, a, b) -> loadAudit.accept(false));
        adminBox.setOnAction(e -> {
            if (!updatingAdmins.get()) {
                loadAudit.accept(false);
            }
        });
        actionBox.setOnAction(e -> loadAudit.accept(false));
        entityBox.setOnAction(e -> loadAudit.accept(false));
        fromPicker.setOnAction(e -> loadAudit.accept(false));
        toPicker.setOnAction(e -> loadAudit.accept(false));
        clearBtn.setOnAction(e -> {
            search.clear();
            adminBox.setValue(TableFilter.ALL);
            actionBox.setValue(TableFilter.ALL);
            entityBox.setValue(TableFilter.ALL);
            fromPicker.setValue(null);
            toPicker.setValue(null);
            loadAudit.accept(false);
        });
        refreshBtn.setOnAction(e -> loadAudit.accept(false));
        loadMoreBtn.setOnAction(e -> loadAudit.accept(true));

        av.getChildren().addAll(
                filterBar(search, adminBox, actionBox, entityBox, fromPicker, toPicker, clearBtn),
                actionRow(countLabel, refreshBtn),
                scroll
        );
        tab.setContent(av);
        loadAudit.accept(false);
        return tab;
    }

    private HBox auditCard(Map<String, Object> item) {
        String actionType = str(item, "action_type").toUpperCase(Locale.ROOT);
        String entityType = str(item, "entity_type").toUpperCase(Locale.ROOT);
        String target = str(item, "target_label");
        String desc = str(item, "description");
        String adminName = str(item, "admin_name");
        String adminUser = str(item, "admin_username");
        String timestamp = str(item, "created_at");

        Node iconNode;
        String badgeStyle;
        String pillStyle;
        switch (actionType) {
            case "CREATE" -> {
                iconNode = UiIcons.plus("#1e6b43");
                badgeStyle = "audit-badge-create";
                pillStyle = "audit-pill-create";
            }
            case "DELETE" -> {
                iconNode = UiIcons.trash("#b91c1c");
                badgeStyle = "audit-badge-delete";
                pillStyle = "audit-pill-delete";
            }
            default -> {
                iconNode = UiIcons.edit("#1d4ed8");
                badgeStyle = "audit-badge-update";
                pillStyle = "audit-pill-update";
            }
        }

        StackPane badge = new StackPane(iconNode);
        badge.getStyleClass().addAll("audit-badge", badgeStyle);

        Label actionPill = new Label(actionType);
        actionPill.getStyleClass().addAll("audit-pill", pillStyle);
        Label entityPill = new Label(entityType);
        entityPill.getStyleClass().addAll("audit-pill", "audit-pill-entity");
        Label targetLabel = new Label(target.isBlank() ? entityType : target);
        targetLabel.getStyleClass().add("audit-target");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label timeLabel = new Label(timestamp);
        timeLabel.getStyleClass().add("audit-time");

        HBox topRow = new HBox(8, actionPill, entityPill, targetLabel, spacer, timeLabel);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label descLabel = new Label(desc);
        descLabel.getStyleClass().add("audit-desc");
        descLabel.setMaxWidth(Double.MAX_VALUE);

        Label actorLabel = new Label("Performed by " + adminName + " (@" + adminUser + ")");
        actorLabel.getStyleClass().add("audit-actor");

        VBox content = new VBox(5, topRow, descLabel, actorLabel);
        HBox.setHgrow(content, Priority.ALWAYS);

        HBox card = new HBox(12, badge, content);
        card.setAlignment(Pos.TOP_LEFT);
        card.getStyleClass().add("audit-card");
        return card;
    }

    private record ReportOption(String code, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Build role-scoped reports tab with live filtering and async PDF/CSV export
    private Tab buildReportsTab(String heading, String subheading, List<ReportOption> options) {
        Tab tab = tab("Reports");
        VBox rv = page(heading, subheading);

        ComboBox<ReportOption> reportBox = new ComboBox<>(FXCollections.observableArrayList(options));
        reportBox.setPrefWidth(260);
        reportBox.getSelectionModel().selectFirst();

        TextField filterField = searchField("Filter report rows by keyword...");
        Button clearBtn = button("Clear", "quiet-button", UiIcons.clear("#2d5547"));
        Button refreshBtn = button("Refresh", "quiet-button", UiIcons.refresh("#2d5547"));
        Button exportPdfBtn = button("Export PDF", "primary-button", UiIcons.download("#ffffff"));
        Button exportCsvBtn = button("Export CSV", "quiet-button", UiIcons.download("#2d5547"));
        Label countLabel = resultCountLabel();

        VBox metricsBox = new VBox(8);
        TableView<Map<String, Object>> previewTable = new TableView<>();
        previewTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        previewTable.setPlaceholder(new Label("No report records available."));
        VBox.setVgrow(previewTable, Priority.ALWAYS);

        ObservableList<Map<String, Object>> masterRows = FXCollections.observableArrayList();
        FilteredList<Map<String, Object>> filteredRows = new FilteredList<>(masterRows, r -> true);
        SortedList<Map<String, Object>> sortedRows = new SortedList<>(filteredRows);
        sortedRows.comparatorProperty().bind(previewTable.comparatorProperty());
        previewTable.setItems(sortedRows);

        final AtomicReference<Map<String, Object>> currentReport = new AtomicReference<>();
        final AtomicReference<List<String>> currentKeys = new AtomicReference<>(List.of());

        Runnable updateControls = () -> {
            int shown = filteredRows.size();
            int total = masterRows.size();
            countLabel.setText("Showing " + shown + " of " + total + " records");
            boolean empty = shown == 0 || currentReport.get() == null;
            exportPdfBtn.setDisable(empty);
            exportCsvBtn.setDisable(empty);
        };

        Runnable applyFilter = () -> {
            String query = filterField.getText();
            String[] keys = currentKeys.get().toArray(String[]::new);
            filteredRows.setPredicate(row -> TableFilter.matchesKeyword(row, query, keys));
            updateControls.run();
        };

        filterField.textProperty().addListener((o, a, b) -> applyFilter.run());
        clearBtn.setOnAction(e -> {
            filterField.clear();
            applyFilter.run();
        });

        Runnable loadSelectedReport = () -> {
            ReportOption selected = reportBox.getValue();
            if (selected == null) {
                return;
            }
            async(ActionType.GET_ROLE_REPORT, Map.of("reportType", selected.code()), v -> {
                Map<String, Object> report = cast(v);
                currentReport.set(report);
                List<String> keys = castStringList(report.get("keys"));
                List<String> headers = castStringList(report.get("headers"));
                currentKeys.set(keys);
                rebuildPreviewColumns(previewTable, keys, headers);
                renderReportMetrics(metricsBox, castList(report.get("metrics")));
                List<Map<String, Object>> reportRows = castList(report.get("rows"));
                masterRows.setAll(reportRows);
                applyFilter.run();
                autoFitTableColumns(previewTable, keys, reportRows);
            }, this::error);
        };

        reportBox.setOnAction(e -> loadSelectedReport.run());
        refreshBtn.setOnAction(e -> loadSelectedReport.run());
        exportPdfBtn.setOnAction(e -> exportReportAsync(true, currentReport.get(), List.copyOf(sortedRows), exportPdfBtn, exportCsvBtn));
        exportCsvBtn.setOnAction(e -> exportReportAsync(false, currentReport.get(), List.copyOf(sortedRows), exportPdfBtn, exportCsvBtn));

        rv.getChildren().addAll(
                metricsBox,
                filterBar(reportBox, filterField, clearBtn),
                actionRow(countLabel, refreshBtn, exportPdfBtn, exportCsvBtn),
                previewTable
        );
        tab.setContent(rv);
        loadSelectedReport.run();
        return tab;
    }

    private void rebuildPreviewColumns(TableView<Map<String, Object>> tableView, List<String> keys, List<String> headers) {
        tableView.getColumns().clear();
        for (int i = 0; i < keys.size() && i < headers.size(); i++) {
            String key = keys.get(i);
            TableColumn<Map<String, Object>, Object> col = new TableColumn<>(headers.get(i));
            col.setCellValueFactory(c -> new SimpleObjectProperty<>(c.getValue().get(key)));
            col.setCellFactory(c -> new TableCell<>() {
                @Override
                protected void updateItem(Object item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setText("");
                        setAlignment(Pos.CENTER_LEFT);
                    } else {
                        setText(item.toString());
                        setAlignment(isNumericCell(key, item) ? Pos.CENTER : Pos.CENTER_LEFT);
                    }
                }
            });
            configureColumnWidths(col);
            tableView.getColumns().add(col);
        }
    }

    private void renderReportMetrics(VBox metricsBox, List<Map<String, Object>> metrics) {
        metricsBox.getChildren().clear();
        if (metrics.isEmpty()) {
            return;
        }
        HBox row = new HBox(12);
        for (Map<String, Object> m : metrics) {
            row.getChildren().add(metric(str(m, "label"), str(m, "value")));
        }
        metricsBox.getChildren().add(row);
    }

    private void exportReportAsync(
            boolean pdf,
            Map<String, Object> reportData,
            List<Map<String, Object>> rows,
            Button exportPdfBtn,
            Button exportCsvBtn) {
        if (reportData == null || rows.isEmpty()) {
            error("No report data available to export.");
            return;
        }
        String rawType = str(reportData, "reportType").toLowerCase(Locale.ROOT).replace('_', '-');
        String ext = pdf ? "pdf" : "csv";
        FileChooser chooser = new FileChooser();
        chooser.setTitle(pdf ? "Export Report as PDF" : "Export Report as CSV");
        chooser.setInitialFileName("campus-" + (rawType.isBlank() ? "report" : rawType) + "." + ext);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                pdf ? "PDF Documents (*.pdf)" : "CSV Files (*.csv)",
                "*." + ext
        ));
        File chosen = chooser.showSaveDialog(stage);
        if (chosen == null) {
            return;
        }
        Path target = chosen.toPath();
        exportPdfBtn.setDisable(true);
        exportCsvBtn.setDisable(true);

        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                if (pdf) {
                    ReportExporter.exportPdf(target, reportData, rows);
                } else {
                    ReportExporter.exportCsv(
                            target,
                            castStringList(reportData.get("keys")),
                            castStringList(reportData.get("headers")),
                            rows
                    );
                }
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            exportPdfBtn.setDisable(false);
            exportCsvBtn.setDisable(false);
            info((pdf ? "PDF" : "CSV") + " report exported to " + chosen.getName());
        });
        task.setOnFailed(e -> {
            exportPdfBtn.setDisable(false);
            exportCsvBtn.setDisable(false);
            Throwable ex = task.getException();
            error(ex == null ? "Failed to export report." : ex.getMessage());
        });
        new Thread(task, "campus-report-export").start();
    }

    private static List<String> castStringList(Object v) {
        if (!(v instanceof List<?> raw)) {
            return List.of();
        }
        return raw.stream().map(o -> Objects.toString(o, "")).toList();
    }

    private void changePasswordDialog() {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle("Change password");
        applyStylesheet(d.getDialogPane());
        GridPane g = grid();
        TextField usernameField = field("Username");
        usernameField.setText(str(user, "username"));
        usernameField.setEditable(false);
        PasswordField newPasswordField = new PasswordField();
        newPasswordField.setPromptText("New password (8–72 characters)");
        newPasswordField.setMaxWidth(420);
        Label feedback = new Label(" ");
        feedback.getStyleClass().add("form-error");

        g.addRow(0, new Label("Username"), usernameField);
        g.addRow(1, new Label("New password"), newPasswordField);
        g.add(feedback, 0, 2, 2, 1);
        d.getDialogPane().setContent(g);

        ButtonType submitType = new ButtonType("Change Password", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(submitType, ButtonType.CANCEL);
        Button submitBtn = (Button) d.getDialogPane().lookupButton(submitType);
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            String newPw = newPasswordField.getText();
            if (newPw == null || newPw.length() < 8) {
                feedback.setText("Password must be at least 8 characters.");
                return;
            }
            submitBtn.setDisable(true);
            feedback.setText("Updating password...");
            async(
                    ActionType.CHANGE_PASSWORD,
                    Map.of("username", usernameField.getText(), "newPassword", newPw),
                    v -> {
                        d.setResult(ButtonType.CANCEL);
                        d.close();
                        Platform.runLater(() -> info("Password updated. Use your new password on your next sign-in."));
                    },
                    err -> {
                        submitBtn.setDisable(false);
                        feedback.setText(err);
                    }
            );
        });

        d.showAndWait();
    }

    private void userDialog(Map<String, Object> row, Runnable done) {
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle(row == null ? "Add account" : "Edit account");
        applyStylesheet(d.getDialogPane());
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
        applyStylesheet(d.getDialogPane());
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

    private FilteredList<Map<String, Object>> bindFilterable(
            TableView<Map<String, Object>> table,
            ObservableList<Map<String, Object>> master,
            Label countLabel,
            String noun,
            Supplier<Predicate<Map<String, Object>>> predicateSupplier
    ) {
        FilteredList<Map<String, Object>> filtered = new FilteredList<>(master, predicateSupplier.get());
        SortedList<Map<String, Object>> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        updateCountAndPlaceholder(filtered, master, table, countLabel, noun);
        return filtered;
    }

    private void updateFilter(
            FilteredList<Map<String, Object>> filtered,
            TableView<Map<String, Object>> table,
            ObservableList<Map<String, Object>> master,
            Label countLabel,
            String noun,
            Predicate<Map<String, Object>> predicate
    ) {
        filtered.setPredicate(predicate);
        updateCountAndPlaceholder(filtered, master, table, countLabel, noun);
    }

    private void updateCountAndPlaceholder(
            FilteredList<Map<String, Object>> filtered,
            ObservableList<Map<String, Object>> master,
            TableView<Map<String, Object>> table,
            Label countLabel,
            String noun
    ) {
        int shown = filtered.size();
        int total = master.size();
        countLabel.setText("Showing " + shown + " of " + total + " " + noun);
        if (total == 0) {
            table.setPlaceholder(new Label("No " + noun + " available yet."));
        } else if (shown == 0) {
            table.setPlaceholder(new Label("No " + noun + " match your current search and filters."));
        } else {
            Object rawKeys = table.getProperties().get("columnKeys");
            if (rawKeys instanceof List<?> list) {
                List<String> keys = list.stream().map(o -> Objects.toString(o, "")).toList();
                autoFitTableColumns(table, keys, master);
            }
        }
    }

    private static void refreshOptions(ComboBox<String> combo, List<String> options) {
        String current = combo.getValue();
        combo.setItems(FXCollections.observableArrayList(options));
        if (current != null && options.contains(current)) {
            combo.setValue(current);
        } else {
            combo.setValue(TableFilter.ALL);
        }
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
        var css = getClass().getResource(STYLESHEET);
        if (css != null) {
            s.getStylesheets().add(css.toExternalForm());
        }
        return s;
    }

    private void applyStylesheet(DialogPane pane) {
        var css = getClass().getResource(STYLESHEET);
        if (css != null) {
            pane.getStylesheets().add(css.toExternalForm());
        }
    }

    private Tab tab(String name) {
        return new Tab(name);
    }

    private VBox page(String title, String subtitle) {
        VBox v = new VBox(12);
        v.setPadding(new Insets(8, 2, 6, 2));
        Label h = new Label(title);
        h.getStyleClass().add("page-title");
        Label sub = new Label(subtitle);
        sub.getStyleClass().add("muted");
        VBox heading = new VBox(4, h, sub);
        v.getChildren().add(heading);
        return v;
    }

    private HBox filterBar(Node... controls) {
        HBox bar = new HBox(10);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("filter-bar");
        bar.getChildren().add(UiIcons.search("#6a7c71"));
        bar.getChildren().addAll(controls);
        return bar;
    }

    private HBox actionRow(Label countLabel, Node... buttons) {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().add(countLabel);
        row.getChildren().add(spacer);
        row.getChildren().addAll(buttons);
        return row;
    }

    private TextField searchField(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        HBox.setHgrow(f, Priority.ALWAYS);
        return f;
    }

    private ComboBox<String> filterBox(String prompt, List<String> items) {
        ComboBox<String> box = new ComboBox<>(FXCollections.observableArrayList(items));
        box.setPromptText(prompt);
        box.setValue(items.get(0));
        box.setMinWidth(140);
        return box;
    }

    private Label resultCountLabel() {
        Label l = new Label("Showing 0 of 0");
        l.getStyleClass().add("result-count");
        return l;
    }

    private TableView<Map<String, Object>> table(String[] keys, String[] names) {
        TableView<Map<String, Object>> t = new TableView<>();
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        t.setPlaceholder(new Label("Nothing to show yet"));
        t.getProperties().put("columnKeys", List.of(keys));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            TableColumn<Map<String, Object>, Object> c = new TableColumn<>(names[i]);
            c.setCellValueFactory(x -> new SimpleObjectProperty<>(x.getValue().get(key)));
            c.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(Object val, boolean empty) {
                    super.updateItem(val, empty);
                    if (empty || val == null) {
                        setText("");
                        setTooltip(null);
                        setAlignment(Pos.CENTER_LEFT);
                    } else {
                        String text = val.toString();
                        setText(text);
                        setTooltip(text.length() > 36 ? new Tooltip(text) : null);
                        setAlignment(isNumericCell(key, val) ? Pos.CENTER : Pos.CENTER_LEFT);
                    }
                }
            });
            configureColumnWidths(c);
            t.getColumns().add(c);
        }
        VBox.setVgrow(t, Priority.ALWAYS);
        return t;
    }

    private static void configureColumnWidths(TableColumn<Map<String, Object>, Object> col) {
        String title = col.getText() == null ? "" : col.getText();
        double base = Math.max(68.0, title.length() * 8.2 + 28.0);
        col.setMinWidth(Math.min(base, 65.0));
        col.setPrefWidth(base);
        col.setMaxWidth(Double.MAX_VALUE);
    }

    // Proportionally size table columns to fit their longest header or cell text
    private static void autoFitTableColumns(
            TableView<Map<String, Object>> table,
            List<String> keys,
            List<Map<String, Object>> rows) {
        if (table == null || keys == null || table.getColumns().isEmpty()) {
            return;
        }
        int colCount = Math.min(keys.size(), table.getColumns().size());
        double[] desired = new double[colCount];
        double totalDesired = 0.0;
        List<Map<String, Object>> safeRows = rows == null ? List.of() : rows;
        int sampleLimit = Math.min(safeRows.size(), 80);

        for (int i = 0; i < colCount; i++) {
            String key = keys.get(i);
            String header = Objects.toString(table.getColumns().get(i).getText(), "");
            int maxChars = header.length();
            for (int r = 0; r < sampleLimit; r++) {
                Map<String, Object> row = safeRows.get(r);
                if (row != null) {
                    int len = Objects.toString(row.get(key), "").length();
                    if (len > maxChars) {
                        maxChars = len;
                    }
                }
            }
            int capped = Math.min(maxChars, 44);
            double w = Math.max(64.0, capped * 8.0 + 28.0);
            desired[i] = w;
            totalDesired += w;
        }

        final double finalTotal = totalDesired;
        Runnable apply = () -> {
            double available = table.getWidth() - 18.0;
            double scale = (available > 200.0 && finalTotal > 0.0) ? (available / finalTotal) : 1.0;
            for (int i = 0; i < colCount; i++) {
                TableColumn<Map<String, Object>, ?> col = table.getColumns().get(i);
                double w = Math.max(58.0, Math.round(desired[i] * scale));
                col.setMinWidth(Math.min(w, 60.0));
                col.setPrefWidth(w);
                col.setMaxWidth(Double.MAX_VALUE);
            }
        };
        Platform.runLater(apply);
    }

    private static boolean isNumericCell(String key, Object val) {
        if (val instanceof Number) {
            return true;
        }
        return key != null && (key.equals("id")
                || key.endsWith("_id")
                || key.equals("capacity")
                || key.equals("enrolled")
                || key.equals("enrolled_count")
                || key.equals("available_seats")
                || key.equals("seats_available")
                || key.equals("academic_year")
                || key.equals("score")
                || key.equals("total_users")
                || key.equals("active_connections"));
    }

    private VBox metric(String label, String number) {
        VBox b = new VBox(6);
        b.setPadding(new Insets(16));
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

    private Button button(String text, String styleClass, Node icon) {
        Button b = icon == null ? new Button(text) : new Button(text, icon);
        b.getStyleClass().add(styleClass);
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
        Alert a = new Alert(Alert.AlertType.INFORMATION, s, ButtonType.OK);
        applyStylesheet(a.getDialogPane());
        a.showAndWait();
    }

    private void error(String s) {
        Alert a = new Alert(Alert.AlertType.WARNING, s, ButtonType.OK);
        applyStylesheet(a.getDialogPane());
        a.showAndWait();
    }

    private void confirm(String message, Runnable action) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
        applyStylesheet(a.getDialogPane());
        a.showAndWait().filter(x -> x == ButtonType.OK).ifPresent(x -> action.run());
    }

    private static Map<String, Object> cast(Object v) {
        if (!(v instanceof Map<?, ?> raw)) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            out.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return out;
    }

    private static List<Map<String, Object>> castList(Object v) {
        if (!(v instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Map<?, ?>) {
                out.add(cast(item));
            }
        }
        return out;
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
        stopConnectedUsersPoller();
        stopUnreadPoller();
        if (connection != null) {
            connection.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
