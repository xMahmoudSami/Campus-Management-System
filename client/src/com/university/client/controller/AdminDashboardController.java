package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.TabPane;

public final class AdminDashboardController {
    private final ClientApp app;
    @FXML private TabPane tabs;
    public AdminDashboardController(ClientApp app) { this.app = app; }
    @FXML
    public void initialize() { app.showAdminTabs(tabs); }
}
