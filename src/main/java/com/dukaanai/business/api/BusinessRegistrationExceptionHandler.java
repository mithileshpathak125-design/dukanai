package com.dukaanai.business.api;

import com.dukaanai.business.application.BusinessEmailAlreadyRegisteredException;
import com.dukaanai.business.application.InvalidBusinessRegistrationException;
import com.dukaanai.business.application.PhoneAlreadyRegisteredException;
import com.dukaanai.catalog.application.CatalogResourceNotFoundException;
import com.dukaanai.catalog.application.InvalidCatalogRequestException;
import com.dukaanai.common.pdf.PdfDocumentGenerationException;
import com.dukaanai.common.InvalidPhoneNumberException;
import com.dukaanai.accounting.application.InvalidAccountingQueryException;
import com.dukaanai.expenses.application.ExpenseNotFoundException;
import com.dukaanai.inventory.application.InventoryResourceNotFoundException;
import com.dukaanai.inventory.application.InvalidInventoryRequestException;
import com.dukaanai.payments.application.IdempotencyConflictException;
import com.dukaanai.payments.application.InvalidPaymentRequestException;
import com.dukaanai.payments.application.PaymentResourceNotFoundException;
import com.dukaanai.reports.application.InvalidReportRequestException;
import com.dukaanai.transactions.application.InvalidInvoiceRequestException;
import com.dukaanai.transactions.application.InvoiceDocumentException;
import com.dukaanai.transactions.application.InvoiceNotFoundException;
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

    @ExceptionHandler(PhoneAlreadyRegisteredException.class)
    public ResponseEntity<ProblemDetail> handleDuplicatePhone(PhoneAlreadyRegisteredException exception) {
        return ResponseEntity.status(409).body(problem(
                409,
                exception.getMessage(),
                "Phone already registered"));
    }

    @ExceptionHandler(InvalidPhoneNumberException.class)
    public ResponseEntity<ProblemDetail> handleInvalidPhone(InvalidPhoneNumberException exception) {
        return ResponseEntity.badRequest().body(problem(
                400,
                exception.getMessage(),
                "Invalid phone number"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(409).body(problem(
                409,
                "The request conflicts with an existing record.",
                "Record conflict"));
    }

    @ExceptionHandler(CatalogResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(CatalogResourceNotFoundException exception) {
        return ResponseEntity.status(404).body(problem(404, exception.getMessage(), "Resource not found"));
    }

    @ExceptionHandler(InvalidCatalogRequestException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCatalogRequest(InvalidCatalogRequestException exception) {
        return ResponseEntity.badRequest().body(problem(400, exception.getMessage(), "Invalid request"));
    }

    @ExceptionHandler(InvoiceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleInvoiceNotFound(InvoiceNotFoundException exception) {
        return ResponseEntity.status(404).body(problem(404, exception.getMessage(), "Resource not found"));
    }

    @ExceptionHandler(InvalidInvoiceRequestException.class)
    public ResponseEntity<ProblemDetail> handleInvalidInvoiceRequest(InvalidInvoiceRequestException exception) {
        return ResponseEntity.badRequest().body(problem(400, exception.getMessage(), "Invalid invoice"));
    }

    @ExceptionHandler({
        InventoryResourceNotFoundException.class,
        PaymentResourceNotFoundException.class,
        ExpenseNotFoundException.class
    })
    public ResponseEntity<ProblemDetail> handleResourceNotFound(RuntimeException exception) {
        return ResponseEntity.status(404).body(problem(404, exception.getMessage(), "Resource not found"));
    }

    @ExceptionHandler({
        InvalidInventoryRequestException.class,
        InvalidPaymentRequestException.class,
        InvalidReportRequestException.class,
        InvalidAccountingQueryException.class
    })
    public ResponseEntity<ProblemDetail> handleInvalidDomainRequest(RuntimeException exception) {
        return ResponseEntity.badRequest().body(problem(400, exception.getMessage(), "Invalid request"));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ProblemDetail> handleIdempotencyConflict(IdempotencyConflictException exception) {
        return ResponseEntity.status(409).body(problem(409, exception.getMessage(), "Idempotency conflict"));
    }

    @ExceptionHandler({PdfDocumentGenerationException.class, InvoiceDocumentException.class})
    public ResponseEntity<ProblemDetail> handlePdfGenerationFailure(RuntimeException exception) {
        return ResponseEntity.internalServerError().body(problem(
                500,
                "The PDF could not be generated. Please try again.",
                "PDF generation failed"));
    }

    private ProblemDetail problem(int status, String detail, String title) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        return problem;
    }
}
