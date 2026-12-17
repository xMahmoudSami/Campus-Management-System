package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.TabPane;

// FXML controller that populates the Student dashboard tabs
public final class StudentDashboardController {
    private final ClientApp app;
    @FXML private TabPane tabs;
    public StudentDashboardController(ClientApp app) { this.app = app; }
    // Populate student tabs once FXML finishes loading
    @FXML
    public void initialize() { app.showStudentTabs(tabs); }
}
