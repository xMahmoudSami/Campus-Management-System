package com.university.client;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;

/**
 * Lightweight inline SVG icon factory (24x24 viewBox scaled cleanly, no emojis).
 */
final class UiIcons {
    private static final String SEARCH =
            "M11 4a7 7 0 1 0 4.9 11.98l4.06 4.06 1.41-1.41-4.06-4.06A7 7 0 0 0 11 4Zm0 2a5 5 0 1 1 0 10 5 5 0 0 1 0-10Z";
    private static final String CLEAR =
            "M18.3 5.71 12 12l6.3 6.29-1.41 1.41L10.59 13.41 4.29 19.7 2.88 18.29 9.17 12 2.88 5.71 4.29 4.3l6.3 6.29 6.29-6.3 1.42 1.42Z";
    private static final String REFRESH =
            "M17.65 6.35A7.95 7.95 0 0 0 12 4a8 8 0 1 0 7.75 10h-2.08A6 6 0 1 1 12 6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35Z";
    private static final String COURSES =
            "M4 5a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v14l-8-3.5L4 19V5Zm2 0v11l6-2.62L18 16V5H6Z";
    private static final String USERS =
            "M12 12a4 4 0 1 0-4-4 4 4 0 0 0 4 4Zm0 2c-3.33 0-8 1.67-8 5v2h16v-2c0-3.33-4.67-5-8-5Z";
    private static final String GRADES =
            "M19 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2Zm-9 14-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8Z";
    private static final String REPORTS =
            "M5 19h14v2H3V3h2v16Zm3-3h2V9H8v7Zm4 0h2V5h-2v11Zm4 0h2v-4h-2v4Z";
    private static final String LOGOUT =
            "M14 17l5-5-5-5v3H7v4h7v3Zm-9 2h5v2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5v2H5v14Z";
    private static final String PLUS =
            "M11 5h2v6h6v2h-6v6h-2v-6H5v-2h6V5Z";
    private static final String EDIT =
            "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25Zm17.71-10.21a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83Z";
    private static final String TRASH =
            "M6 7h12v13a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V7Zm3-4h6l1 1h4v2H4V4h4l1-1Z";
    private static final String LOCK =
            "M18 8h-1V6a5 5 0 0 0-10 0v2H6a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V10a2 2 0 0 0-2-2Zm-6 9a2 2 0 1 1 0-4 2 2 0 0 1 0 4Zm3.1-9H8.9V6a3.1 3.1 0 0 1 6.2 0v2Z";
    private static final String DOWNLOAD =
            "M5 20h14v-2H5v2Zm7-16v8.17l3.59-3.58L17 10l-5 5-5-5 1.41-1.41L11 12.17V4h1Z";
    private static final String ACTIVITY =
            "M3 13h4l2.5-6 4 10 2.5-4H21v-2h-4.1l-1.9 3-3.5-8.5L8.2 11H3v2Z";
    private static final String CHAT =
            "M4 4h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H8l-4 4V6a2 2 0 0 1 2-2Zm2 4v2h12V8H6Zm0 4v2h8v-2H6Z";
    private static final String BELL =
            "M12 22a2 2 0 0 0 2-2h-4a2 2 0 0 0 2 2Zm6-6v-5a6 6 0 1 0-12 0v5l-2 2v1h16v-1l-2-2Z";
    private static final String SEND =
            "M2 21 23 12 2 3v7l15 2-15 2v7Z";

    private UiIcons() {}

    static Node search(String hexColor) { return icon(SEARCH, hexColor, 14); }
    static Node clear(String hexColor) { return icon(CLEAR, hexColor, 13); }
    static Node refresh(String hexColor) { return icon(REFRESH, hexColor, 14); }
    static Node courses(String hexColor) { return icon(COURSES, hexColor, 15); }
    static Node users(String hexColor) { return icon(USERS, hexColor, 15); }
    static Node grades(String hexColor) { return icon(GRADES, hexColor, 15); }
    static Node reports(String hexColor) { return icon(REPORTS, hexColor, 15); }
    static SVGPath logoutShape(String hexColor) {
        SVGPath path = new SVGPath();
        path.setContent(LOGOUT);
        path.setFill(Color.web(hexColor));
        double scale = 16.0 / 24.0;
        path.setScaleX(scale);
        path.setScaleY(scale);
        return path;
    }
    static Node plus(String hexColor) { return icon(PLUS, hexColor, 14); }
    static Node edit(String hexColor) { return icon(EDIT, hexColor, 14); }
    static Node trash(String hexColor) { return icon(TRASH, hexColor, 14); }
    static Node lock(String hexColor) { return icon(LOCK, hexColor, 15); }
    static Node download(String hexColor) { return icon(DOWNLOAD, hexColor, 14); }
    static Node activity(String hexColor) { return icon(ACTIVITY, hexColor, 15); }
    static Node chat(String hexColor) { return icon(CHAT, hexColor, 15); }
    static Node bell(String hexColor) { return icon(BELL, hexColor, 15); }
    static Node send(String hexColor) { return icon(SEND, hexColor, 14); }

    // Scale an SVG path into a non-interactive icon node
    private static Node icon(String pathData, String hexColor, double sizePx) {
        SVGPath path = new SVGPath();
        path.setContent(pathData);
        path.setFill(Color.web(hexColor));
        double scale = sizePx / 24.0;
        path.setScaleX(scale);
        path.setScaleY(scale);
        Group group = new Group(path);
        group.setMouseTransparent(true);
        return group;
    }
}
