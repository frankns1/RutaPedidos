package com.rutapedidos.web.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class AppConfig {
    private static final Properties DATA = new Properties();
    static {
        try (InputStream in = AppConfig.class.getResourceAsStream("/rutapedidos.properties")) {
            if (in == null) throw new IllegalStateException("Falta rutapedidos.properties");
            DATA.load(in);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
    private AppConfig() {}

    public static String get(String key) {
        String env = System.getenv("RUTAPEDIDOS_" + key.toUpperCase().replace('.', '_'));
        return env != null && !env.isBlank() ? env : DATA.getProperty(key, "").trim();
    }
    public static String dbPassword() {
        String value = System.getenv("RUTAPEDIDOS_DB_PASSWORD");
        if (value == null || value.isBlank()) {
            value = System.getProperty("rutapedidos.db.password", "");
        }
        if (value == null || value.isBlank()) {
            value = DATA.getProperty("db.password", "");
        }
        return value;
    }
}
