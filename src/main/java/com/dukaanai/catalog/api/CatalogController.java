package com.dukaanai.catalog.api;

import com.dukaanai.catalog.application.CatalogService;
import com.dukaanai.catalog.application.CatalogService.Category;
import com.dukaanai.catalog.application.CatalogService.Party;
import com.dukaanai.catalog.application.CatalogService.Product;
import com.dukaanai.catalog.application.CatalogService.Unit;
import com.dukaanai.common.pdf.PdfDownloadResponse;
import com.dukaanai.common.pdf.PdfTableDocument;
import com.dukaanai.security.AuthenticatedBusinessUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final CatalogService catalogService;
    private final PdfTableDocument pdfTableDocument;

    public CatalogController(CatalogService catalogService, PdfTableDocument pdfTableDocument) {
        this.catalogService = catalogService;
        this.pdfTableDocument = pdfTableDocument;
    }

    @GetMapping("/units")
    public List<Unit> units(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return catalogService.listUnits(user.businessId());
    }

    @GetMapping(value = "/units/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> unitsPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Unit> units = catalogService.listUnits(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Units",
                List.of("Name", "Abbreviation", "Decimal places"),
                units.stream().map(unit -> pdfTableDocument.row(
                        unit.name(), unit.abbreviation(), unit.decimalPlaces())).toList());
        return PdfDownloadResponse.of(pdf, "units.pdf", inline);
    }

    @PostMapping("/units")
    public Unit createUnit(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody UnitRequest request) {
        return catalogService.createUnit(user.businessId(), request);
    }

    @GetMapping("/categories")
    public List<Category> categories(@AuthenticationPrincipal AuthenticatedBusinessUser user) {
        return catalogService.listCategories(user.businessId());
    }

    @GetMapping(value = "/categories/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> categoriesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Category> categories = catalogService.listCategories(user.businessId());
        byte[] pdf = pdfTableDocument.render(
                "Product categories",
                List.of("Name", "Category ID"),
                categories.stream().map(category -> pdfTableDocument.row(
                        category.name(), category.id())).toList());
        return PdfDownloadResponse.of(pdf, "product-categories.pdf", inline);
    }

    @PostMapping("/categories")
    public Category createCategory(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody CategoryRequest request) {
        return catalogService.createCategory(user.businessId(), request.name());
    }

    @GetMapping("/products")
    public List<Product> products(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) String search) {
        return catalogService.listProducts(user.businessId(), search);
    }

    @GetMapping(value = "/products/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> productsPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Product> products = catalogService.listProducts(user.businessId(), search);
        byte[] pdf = pdfTableDocument.render(
                "Products",
                List.of("SKU", "Product", "Type", "Sale price", "Purchase price", "Tax rate", "Active"),
                products.stream().map(product -> pdfTableDocument.row(
                        product.sku(),
                        product.name(),
                        product.productType(),
                        product.salePrice(),
                        product.purchasePrice(),
                        product.taxRate(),
                        product.active())).toList());
        return PdfDownloadResponse.of(pdf, "products.pdf", inline);
    }

    @PostMapping("/products")
    public Product createProduct(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody ProductRequest request) {
        return catalogService.createProduct(user.businessId(), request);
    }

    @PutMapping("/products/{productId}")
    public Product updateProduct(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductRequest request) {
        return catalogService.updateProduct(user.businessId(), productId, request);
    }

    @DeleteMapping("/products/{productId}")
    public ResponseEntity<Void> archiveProduct(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID productId) {
        catalogService.archiveProduct(user.businessId(), productId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/parties")
    public List<Party> parties(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String search) {
        return catalogService.listParties(user.businessId(), type, search);
    }

    @GetMapping(value = "/parties/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> partiesPdf(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "false") boolean inline) {
        List<Party> parties = catalogService.listParties(user.businessId(), type, search);
        byte[] pdf = pdfTableDocument.render(
                "Customers and suppliers",
                List.of("Type", "Name", "Email", "Phone", "GSTIN", "Opening balance"),
                parties.stream().map(party -> pdfTableDocument.row(
                        party.partyType(),
                        party.name(),
                        party.email(),
                        party.phone(),
                        party.gstin(),
                        party.openingBalance() + " " + party.openingBalanceType())).toList());
        return PdfDownloadResponse.of(pdf, "customers-suppliers.pdf", inline);
    }

    @PostMapping("/parties")
    public Party createParty(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @Valid @RequestBody PartyRequest request) {
        return catalogService.createParty(user.businessId(), request);
    }

    @PutMapping("/parties/{partyId}")
    public Party updateParty(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID partyId,
            @Valid @RequestBody PartyRequest request) {
        return catalogService.updateParty(user.businessId(), partyId, request);
    }

    @DeleteMapping("/parties/{partyId}")
    public void archiveParty(
            @AuthenticationPrincipal AuthenticatedBusinessUser user,
            @PathVariable UUID partyId) {
        catalogService.archiveParty(user.businessId(), partyId);
    }

    public record UnitRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Size(max = 20) String abbreviation,
            @jakarta.validation.constraints.Min(0)
            @jakarta.validation.constraints.Max(6) int decimalPlaces) {
    }

    public record CategoryRequest(@NotBlank @Size(max = 120) String name) {
    }

    public record ProductRequest(
            UUID categoryId,
            @NotNull UUID unitId,
            @Size(max = 80) String sku,
            @Size(max = 100) String barcode,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 4000) String description,
            @Pattern(regexp = "(?i)stock|service") String productType,
            @NotNull @DecimalMin("0") BigDecimal salePrice,
            @NotNull @DecimalMin("0") BigDecimal purchasePrice,
            @Size(max = 80) String taxClassification,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal taxRate) {
    }

    public record PartyRequest(
            @NotBlank @Pattern(regexp = "(?i)customer|supplier|both") String partyType,
            @NotBlank @Size(max = 200) String name,
            @Email @Size(max = 320) String email,
            @Size(max = 32) String phone,
            @Pattern(regexp = "(?i)[0-9A-Z]{15}") String gstin,
            @DecimalMin("0") BigDecimal openingBalance,
            @Pattern(regexp = "(?i)receivable|payable") String openingBalanceType,
            java.time.LocalDate openingBalanceDate,
            @Size(max = 4000) String notes) {
    }
}
