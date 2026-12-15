package com.settled.backend.utils;

public final class QueryUtil {

    private QueryUtil() {}

    public static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
