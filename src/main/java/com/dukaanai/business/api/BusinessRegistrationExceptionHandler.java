package com.dukaanai.business.api;

import com.dukaanai.business.application.BusinessEmailAlreadyRegisteredException;
import com.dukaanai.business.application.InvalidBusinessRegistrationException;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class BusinessRegistrationExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new TreeMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.putIfAbsent(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = problem(400, "Request validation failed.", "Validation failed");
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(InvalidBusinessRegistrationException.class)
    public ResponseEntity<ProblemDetail> handleInvalidRegistration(
            InvalidBusinessRegistrationException exception) {
        return ResponseEntity.badRequest().body(problem(
                400,
                exception.getMessage(),
                "Invalid business registration"));
    }

    @ExceptionHandler(BusinessEmailAlreadyRegisteredException.class)
    public ResponseEntity<ProblemDetail> handleDuplicateEmail(
            BusinessEmailAlreadyRegisteredException exception) {
        return ResponseEntity.status(409).body(problem(
                409,
                exception.getMessage(),
                "Email already registered"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(409).body(problem(
                409,
                "The registration conflicts with an existing business record.",
                "Business registration conflict"));
    }

    private ProblemDetail problem(int status, String detail, String title) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        return problem;
    }
}
