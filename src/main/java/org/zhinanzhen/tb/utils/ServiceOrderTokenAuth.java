package org.zhinanzhen.tb.utils;

/** Shared credential for service-order integrations and their prerequisite endpoints. */
public final class ServiceOrderTokenAuth {
    public static final String TOKEN = "SO_20261130_f47c2e8a61bd4093957e2c8f1b0a6d93";
    public static final int ADVISER_ID = 1000239;

    private ServiceOrderTokenAuth() {
    }

    public static boolean isValid(String token) {
        return TOKEN.equals(token);
    }

    /** Omitted tokens use the existing session permissions; supplied tokens must match exactly. */
    public static boolean authorizeOptional(String token) {
        if (token == null)
            return false;
        if (!isValid(token))
            throw new IllegalArgumentException("token无效，无权访问该接口。");
        return true;
    }
}
