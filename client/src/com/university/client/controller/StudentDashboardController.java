package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.TabPane;

public final class StudentDashboardController {
    private final ClientApp app;
    @FXML private TabPane tabs;
    public StudentDashboardController(ClientApp app) { this.app = app; }
    @FXML
    public void initialize() { app.showStudentTabs(tabs); }
}
