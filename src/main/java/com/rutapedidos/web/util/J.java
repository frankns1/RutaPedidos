package com.rutapedidos.web.util;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class J {
    private static final Gson GSON = new Gson();
    private J() {}
    public static JsonObject body(HttpServletRequest req) throws IOException {
        try {
            String input = new String(req.getInputStream().readNBytes(128 * 1024), StandardCharsets.UTF_8);
            JsonElement parsed = com.google.gson.JsonParser.parseString(input);
            if (!parsed.isJsonObject()) throw new IllegalArgumentException("Se esperaba un objeto JSON.");
            return parsed.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new IllegalArgumentException("Los datos enviados no tienen formato válido.");
        }
    }
    public static void reply(HttpServletResponse res, int code, Object data) throws IOException {
        res.setStatus(code);
        res.setCharacterEncoding("UTF-8");
        res.setContentType("application/json; charset=UTF-8");
        res.setHeader("Cache-Control", "no-store");
        GSON.toJson(data, res.getWriter());
    }
    public static void error(HttpServletResponse res, int code, String message) throws IOException {
        reply(res, code, Map.of("ok", false, "error", message));
    }
    public static String str(JsonObject obj, String key) {
        JsonElement v = obj.get(key);
        return v == null || v.isJsonNull() ? "" : v.getAsString().trim();
    }
    public static String string(JsonObject obj, String key, int max, boolean required) {
        String value = str(obj, key);
        if (required && value.isBlank()) throw new IllegalArgumentException("Completa el campo " + key + ".");
        if (value.length() > max) throw new IllegalArgumentException("El campo " + key + " es demasiado largo.");
        return value;
    }
    public static long num(JsonObject obj, String key, long min, long max) {
        try {
            long value = obj.get(key).getAsLong();
            if (value < min || value > max) throw new NumberFormatException();
            return value;
        } catch (Exception e) {
            throw new IllegalArgumentException("El campo " + key + " no tiene un valor válido.");
        }
    }
    public static boolean bool(JsonObject obj, String key, boolean defaultValue) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsBoolean() : defaultValue;
    }
    public static JsonArray array(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonArray() ? obj.getAsJsonArray(key) : new JsonArray();
    }
    public static List<Map<String, Object>> rows(ResultSet rs) throws SQLException {
        List<Map<String, Object>> list = new ArrayList<>();
        while (rs.next()) list.add(row(rs));
        return list;
    }
    public static Map<String, Object> row(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            Object value = rs.getObject(i);
            row.put(meta.getColumnLabel(i), value instanceof java.math.BigDecimal bd ? bd.longValue() : value);
        }
        return row;
    }
    public static String bearer(HttpServletRequest req) {
        String value = req.getHeader("Authorization");
        return value != null && value.startsWith("Bearer ") ? value.substring(7).trim() : "";
    }
    public static boolean validEmail(String v) {
        return v.length() <= 320 && v.matches("(?i)^[A-Z0-9._%+\\-]+@[A-Z0-9.\\-]+\\.[A-Z]{2,}$");
    }
}
