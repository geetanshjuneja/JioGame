package com.jiogame.controllers;

/** Paths shared by controllers and the session authentication filter. */
public final class ApiPaths {
    public static final String ROOT = "/api";
    public static final String LOGIN = ROOT + "/login";
    public static final String REGISTER = ROOT + "/register";
    public static final String SESSION = ROOT + "/session";
    public static final String LEADERBOARD = ROOT + "/leaderboard";
    public static final String ADMIN_GAMES = ROOT + "/admin/games";

    private ApiPaths() {}
}
