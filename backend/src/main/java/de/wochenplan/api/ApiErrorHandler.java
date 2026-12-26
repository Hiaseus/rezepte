package de.wochenplan.api;

import jakarta.persistence.OptimisticLockException;
import org.springframework.dao.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

/** Scoped to B's controllers so the import package can own its error codes independently. */
@RestControllerAdvice(assignableTypes = {RecipeController.class, PlanController.class})
public class ApiErrorHandler {
    public record Error(String code, String message, Map<String, String> fields) {}
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Error> application(ApiException error) {
        return ResponseEntity.status(error.status).body(new Error(error.code, error.getMessage(), error.fields));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class,
            HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<Error> invalid(Exception error) {
        return ResponseEntity.badRequest().body(new Error("VALIDATION", "Bitte eine gültige JSON-Anfrage senden.", Map.of()));
    }
    @ExceptionHandler({OptimisticLockException.class, OptimisticLockingFailureException.class,
            PessimisticLockingFailureException.class, jakarta.persistence.PessimisticLockException.class,
            jakarta.persistence.LockTimeoutException.class})
    public ResponseEntity<Error> conflict(Exception error) {
        return ResponseEntity.status(409).body(new Error("CONFLICT",
                "Gleichzeitige Änderung. Bitte neu laden und erneut versuchen.", Map.of()));
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Error> internal(Exception error) {
        return ResponseEntity.status(500).body(new Error("INTERNAL",
                "Die Anfrage konnte nicht abgeschlossen werden. Bitte erneut versuchen.", Map.of()));
    }
}
