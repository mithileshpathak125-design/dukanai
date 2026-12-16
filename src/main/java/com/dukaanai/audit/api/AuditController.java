package com.dukaanai.audit.api;

import com.dukaanai.audit.application.AuditService;
import com.dukaanai.audit.application.AuditService.AuditLog;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import com.dukaanai.security.AuthenticatedBusinessUser;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditService auditService;
    private final PdfTableDocument pdfTableDocument;

    public AuditController(AuditService auditService, PdfTableDocument pdfTableDocument) {
        this.auditService = auditService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @GetMapping
    public List<AuditLog> list(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return auditService.list(user.businessId());
    }

    @GetMapping(value = "/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> listPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<AuditLog> logs = auditService.list(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Audit history",
                List.of("Date", "Actor", "Action", "Entity", "Entity ID", "Result"),
                logs.stream().map(log -> pdfTableDocument.row(
                        log.createdAt(),
                        log.actorName(),
                        log.action(),
                        log.entityType(),
                        log.entityId(),
                        log.result())).toList());
        return PdfDownloadResponse.of(pdf, "audit-history.pdf", inline);
    }
}
