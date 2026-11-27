package com.round13.backend.database;

import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Arrays;

public final class BaselineTransitionCli {
    private BaselineTransitionCli() {}

    public static void main(String[] args) throws Exception {
        if (!Arrays.equals(args, new String[]{"--apply"})) {
            throw new IllegalArgumentException("Explicit --apply is required; stop the application before running");
        }
        var source = new DriverManagerDataSource(required("SPRING_DATASOURCE_URL"),
                required("SPRING_DATASOURCE_USERNAME"), required("SPRING_DATASOURCE_PASSWORD"));
        boolean changed = new BaselineTransition(source, required("ROUND13_BASELINE_SCHEMA")).apply();
        System.out.println(changed ? "Schema upgraded and legacy history retired" : "Baseline already validated; no changes");
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing environment variable " + name);
        return value;
    }
}
