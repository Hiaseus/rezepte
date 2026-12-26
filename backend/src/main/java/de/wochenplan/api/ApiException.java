package de.wochenplan.api;

import java.util.Map;

public class ApiException extends RuntimeException {
    public final int status;
    public final String code;
    public final Map<String, String> fields;
    public ApiException(int status, String code, String message, Map<String, String> fields) {
        super(message); this.status = status; this.code = code; this.fields = fields;
    }
    public static ApiException missing() {
        return new ApiException(404, "NOT_FOUND", "Der angeforderte Datensatz wurde nicht gefunden.", Map.of());
    }
    public static ApiException conflict(String message) {
        return new ApiException(409, "CONFLICT", message, Map.of());
    }
}
