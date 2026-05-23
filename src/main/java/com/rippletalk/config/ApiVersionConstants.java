package com.rippletalk.config;

public final class ApiVersionConstants {

    private ApiVersionConstants() {}

    public static final String API_BASE = "/api";
    public static final String V1 = API_BASE + "/v1";

    public static final String V1_AUTH     = V1 + "/auth";
    public static final String V1_MESSAGES = V1 + "/messages";
    public static final String V1_GROUPS   = V1 + "/groups";

    public static final String WS_ENDPOINT = "/ws-chat";
}
