package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.TabPane;

// FXML controller that populates the Instructor dashboard tabs
public final class InstructorDashboardController {
    private final ClientApp app;
    @FXML private TabPane tabs;
    public InstructorDashboardController(ClientApp app) { this.app = app; }
    // Populate instructor tabs once FXML finishes loading
    @FXML
    public void initialize() { app.showInstructorTabs(tabs); }
}
