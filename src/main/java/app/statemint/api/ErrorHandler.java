package app.statemint.api;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Errors look like {"status":400,"error":"not_pdf_type","message":"…","path":"…","timestamp":"…"}. */
@RestControllerAdvice
public class ErrorHandler {
    private static final Logger log = LoggerFactory.getLogger(ErrorHandler.class);

    static ResponseEntity<Map<String, Object>> send(HttpStatus s, String code, String msg, HttpServletRequest req) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("status", s.value());
        b.put("error", code);
        b.put("message", msg);
        b.put("path", req.getRequestURI());
        b.put("timestamp", Instant.now());
        return ResponseEntity.status(s).body(b);
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> api(ApiException e, HttpServletRequest req) {
        return send(e.status(), e.code(), e.getMessage(), req);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> tooBig(MaxUploadSizeExceededException e, HttpServletRequest req) {
        return send(HttpStatus.CONTENT_TOO_LARGE, "file_too_large", "The file is larger than the 10 MB limit.", req);
    }

    @ExceptionHandler(MultipartException.class)
    ResponseEntity<Map<String, Object>> multipart(MultipartException e, HttpServletRequest req) {
        return send(HttpStatus.BAD_REQUEST, "bad_upload", "The upload was malformed. Send the PDF as multipart/form-data in a field called 'file'.", req);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<Map<String, Object>> mediaType(HttpMediaTypeNotSupportedException e, HttpServletRequest req) {
        return send(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "unsupported_media_type", "Send the PDF as multipart/form-data in a field called 'file'.", req);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, Object>> method(HttpRequestMethodNotSupportedException e, HttpServletRequest req) {
        return send(HttpStatus.METHOD_NOT_ALLOWED, "method_not_allowed", e.getMethod() + " is not supported here", req);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<Map<String, Object>> notFound(NoResourceFoundException e, HttpServletRequest req) {
        return send(HttpStatus.NOT_FOUND, "not_found", "No such endpoint", req);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> other(Exception e, HttpServletRequest req) {
        log.error("Unhandled error on {}", req.getRequestURI(), e);
        return send(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "Something went wrong reading this statement", req);
    }
}
