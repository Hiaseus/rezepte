package de.wochenplan.imports;

import java.util.Map;

/** Expected, safe-to-display import failure; never includes response bodies or stack traces. */
public final class ImportException extends RuntimeException {
    private final String code;
    private final Map<String, String> fields;

    public ImportException(String code, String message) {
        this(code, message, Map.of());
    }

    public ImportException(String code, String message, Map<String, String> fields) {
        super(message);
        this.code = code;
        this.fields = Map.copyOf(fields);
    }

    public String code() {
        return code;
    }

    public Map<String, String> fields() {
        return fields;
    }
}
