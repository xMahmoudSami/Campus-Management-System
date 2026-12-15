package com.university.shared.protocol;

/** Operations supported by the client-server protocol. */
public enum ActionType {
    LOGIN, LOGOUT,
    GET_PROFILE, UPDATE_PROFILE,
    GET_COURSES, REGISTER_COURSE, DROP_COURSE, VIEW_GRADES,
    GET_ASSIGNED_COURSES, GET_CLASS_LIST, UPDATE_GRADE,
    MANAGE_USER, ADD_COURSE, UPDATE_COURSE, DELETE_COURSE, GET_REPORTS
}
