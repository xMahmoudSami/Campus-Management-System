package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.TabPane;

// FXML controller that populates the Admin dashboard tabs
public final class AdminDashboardController {
    private final ClientApp app;
    @FXML private TabPane tabs;
    public AdminDashboardController(ClientApp app) { this.app = app; }
    // Populate admin tabs once FXML finishes loading
    @FXML
    public void initialize() { app.showAdminTabs(tabs); }
}
