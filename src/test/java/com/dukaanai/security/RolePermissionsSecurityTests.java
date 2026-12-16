package com.dukaanai.security;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(RolePermissionsSecurityTests.TestEndpoints.class)
@AutoConfigureMockMvc
@Import({SecurityConfiguration.class, RolePermissionsSecurityTests.TestEndpoints.class})
class RolePermissionsSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SessionService sessionService;

    @Test
    void cashierCanReadCatalogButCannotWriteToIt() throws Exception {
        mockMvc.perform(get("/api/v1/products").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/products").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isForbidden());
    }

    @Test
    void cashierCanCreateSalesButCannotAdjustInventory() throws Exception {
        mockMvc.perform(post("/api/v1/sales/invoices").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/inventory/adjustments").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isForbidden());
    }

    @Test
    void inventoryRoleCanAdjustStockButCannotCreateSales() throws Exception {
        mockMvc.perform(post("/api/v1/inventory/adjustments").header("Authorization", bearerTokenFor("inventory")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/sales/invoices").header("Authorization", bearerTokenFor("inventory")))
                .andExpect(status().isForbidden());
    }

    @Test
    void auditHistoryIsRestrictedToAuditRoles() throws Exception {
        mockMvc.perform(get("/api/v1/audit").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit").header("Authorization", bearerTokenFor("auditor")))
                .andExpect(status().isOk());
    }

    @Test
    void expenseAndAccountingRoutesAreScopedToFinanceRoles() throws Exception {
        mockMvc.perform(get("/api/v1/expenses").header("Authorization", bearerTokenFor("cashier")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/expenses").header("Authorization", bearerTokenFor("auditor")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/expenses").header("Authorization", bearerTokenFor("accountant")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/accounting/trial-balance").header("Authorization", bearerTokenFor("accountant")))
                .andExpect(status().isOk());
    }

    private String bearerTokenFor(String role) {
        String token = role + "-token";
        when(sessionService.authenticate(token)).thenReturn(Optional.of(
                new AuthenticatedBusinessUser(UUID.randomUUID(), UUID.randomUUID(), role)));
        return "Bearer " + token;
    }

    @RestController
    static class TestEndpoints {

        @GetMapping("/api/v1/products")
        String products() {
            return "products";
        }

        @PostMapping("/api/v1/products")
        String createProduct() {
            return "created";
        }

        @PostMapping("/api/v1/sales/invoices")
        String createSale() {
            return "created";
        }

        @PostMapping("/api/v1/inventory/adjustments")
        String adjustInventory() {
            return "adjusted";
        }

        @GetMapping("/api/v1/audit")
        String audit() {
            return "audit";
        }

        @GetMapping("/api/v1/expenses")
        String expenses() {
            return "expenses";
        }

        @PostMapping("/api/v1/expenses")
        String createExpense() {
            return "created";
        }

        @GetMapping("/api/v1/accounting/trial-balance")
        String trialBalance() {
            return "trial balance";
        }
    }
}
