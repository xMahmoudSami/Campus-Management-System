package com.university.client.controller;

import com.university.client.ClientApp;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

// FXML controller for the login screen
public final class LoginController {
    private final ClientApp app;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private Label status;
    @FXML private Button signIn;

    public LoginController(ClientApp app) { this.app = app; }

    // Forward sign-in submission to ClientApp
    @FXML
    public void submit() {
        app.submitLogin(username.getText(), password.getText(), status, signIn);
    }
}
