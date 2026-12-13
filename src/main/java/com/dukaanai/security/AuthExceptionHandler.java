package com.dukaanai.security;

import com.dukaanai.common.InvalidPhoneNumberException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class AuthExceptionHandler {

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCredentials(InvalidCredentialsException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
        problem.setTitle("Authentication failed");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(InvalidOtpException.class)
    public ResponseEntity<ProblemDetail> handleInvalidOtp(InvalidOtpException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem(
                HttpStatus.UNAUTHORIZED,
                exception.getMessage(),
                "Phone verification failed"));
    }

    @ExceptionHandler(OtpDeliveryUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleOtpDeliveryUnavailable(
            OtpDeliveryUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                exception.getMessage(),
                "Phone verification unavailable"));
    }

    @ExceptionHandler(OtpRateLimitException.class)
    public ResponseEntity<ProblemDetail> handleOtpRateLimit(OtpRateLimitException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(problem(
                HttpStatus.TOO_MANY_REQUESTS,
                exception.getMessage(),
                "Please wait before retrying"));
    }

    @ExceptionHandler(InvalidPhoneNumberException.class)
    public ResponseEntity<ProblemDetail> handleInvalidPhone(InvalidPhoneNumberException exception) {
        return ResponseEntity.badRequest().body(problem(
                HttpStatus.BAD_REQUEST,
                exception.getMessage(),
                "Invalid phone number"));
    }

    private ProblemDetail problem(HttpStatus status, String detail, String title) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status.value()), detail);
        problem.setTitle(title);
        return problem;
    }
}
