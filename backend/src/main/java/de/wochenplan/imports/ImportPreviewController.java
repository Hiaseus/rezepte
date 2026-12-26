package de.wochenplan.imports;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** REST adapter for the API-contract import-preview operation. */
@RestController
@RequestMapping("/api/imports")
public final class ImportPreviewController {
    private final ImportPreviewService service;

    public ImportPreviewController() {
        this(new ImportPreviewService());
    }

    ImportPreviewController(ImportPreviewService service) {
        this.service = service;
    }

    @PostMapping("/preview")
    public ImportPreview preview(@RequestBody PreviewRequest request) {
        if (request == null) {
            throw new ImportException("URL", "Die Importanfrage fehlt.");
        }
        return service.preview(request.url());
    }

    @ExceptionHandler(ImportException.class)
    public ResponseEntity<ApiError> importFailure(ImportException failure) {
        return ResponseEntity.badRequest().body(
                new ApiError(failure.code(), failure.getMessage(), failure.fields()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class,
            HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<ApiError> malformedJson() {
        return ResponseEntity.badRequest().body(
                new ApiError("VALIDATION", "Die Importanfrage enthält kein gültiges JSON.", Map.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                new ApiError("INTERNAL", "Die Importvorschau konnte intern nicht erstellt werden.", Map.of()));
    }

    public record PreviewRequest(String url, boolean rightsConfirmed) {
    }

    public record ApiError(String code, String message, Map<String, String> fields) {
    }
}
