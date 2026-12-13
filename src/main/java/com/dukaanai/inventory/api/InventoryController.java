package com.dukaanai.inventory.api;

import com.dukaanai.inventory.application.InventoryService;
import com.dukaanai.inventory.application.InventoryService.StockItem;
import com.dukaanai.inventory.application.InventoryService.StockMovement;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import com.dukaanai.security.AuthenticatedBusinessUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryService inventoryService;
    private final PdfTableDocument pdfTableDocument;

    public InventoryController(InventoryService inventoryService, PdfTableDocument pdfTableDocument) {
        this.inventoryService = inventoryService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @GetMapping("/stock")
    public List<StockItem> stock(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return inventoryService.stockOnHand(user.businessId());
    }

    @GetMapping(value = "/stock/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> stockPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<StockItem> items = inventoryService.stockOnHand(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Inventory on hand",
                List.of("Product", "SKU", "Warehouse", "Quantity"),
                items.stream().map(item -> pdfTableDocument.row(
                        item.productName(), item.sku(), item.warehouseName(), item.quantity())).toList());
        return PdfDownloadResponse.of(pdf, "inventory-on-hand.pdf", inline);
    }

    @GetMapping("/products/{productId}/movements")
    public List<StockMovement> movements(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID productId) {
        return inventoryService.movements(user.businessId(), productId);
    }

    @GetMapping(value = "/products/{productId}/movements/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> movementsPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID productId,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<StockMovement> movements = inventoryService.movements(user.businessId(), productId);
        byte[] pdf = pdfTableDocument.render(
                "Product stock movements",
                List.of("Date", "Type", "Quantity change", "Source", "Reason"),
                movements.stream().map(movement -> pdfTableDocument.row(
                        movement.createdAt(),
                        movement.movementType(),
                        movement.quantityDelta(),
                        movement.sourceType(),
                        movement.reason())).toList());
        return PdfDownloadResponse.of(pdf, "stock-movements-" + productId + ".pdf", inline);
    }

    @PostMapping("/adjustments")
    public StockMovement adjust(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody StockAdjustmentRequest request) {
        return inventoryService.adjust(user, request);
    }

    @GetMapping("/warehouses")
    public List<Warehouse> warehouses(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return inventoryService.warehouses(user.businessId());
    }

    @GetMapping(value = "/warehouses/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> warehousesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Warehouse> warehouses = inventoryService.warehouses(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Warehouses",
                List.of("Warehouse", "Branch ID", "Default"),
                warehouses.stream().map(warehouse -> pdfTableDocument.row(
                        warehouse.name(), warehouse.branchId(), warehouse.defaultWarehouse())).toList());
        return PdfDownloadResponse.of(pdf, "warehouses.pdf", inline);
    }

    public record StockAdjustmentRequest(
            @NotNull UUID warehouseId,
            @NotNull UUID productId,
            @NotNull @DecimalMin(value = "-1000000000", inclusive = false) BigDecimal quantityDelta,
            @NotBlank @Size(max = 500) String reason) {
    }

    public record Warehouse(UUID id, UUID branchId, String name, boolean defaultWarehouse) {
    }
}
