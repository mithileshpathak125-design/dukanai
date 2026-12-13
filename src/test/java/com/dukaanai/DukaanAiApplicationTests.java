package com.dukaanai;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dukaanai.business.api.BusinessRegistrationController;
import com.dukaanai.business.api.BusinessRegistrationExceptionHandler;
import com.dukaanai.business.api.dto.BusinessRegistrationRequest;
import com.dukaanai.business.api.dto.BusinessRegistrationResponse;
import com.dukaanai.business.application.BusinessEmailAlreadyRegisteredException;
import com.dukaanai.business.application.BusinessRegistrationService;
import com.dukaanai.common.ApiInfoController;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({ApiInfoController.class, BusinessRegistrationController.class})
@Import(BusinessRegistrationExceptionHandler.class)
class DukaanAiApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BusinessRegistrationService registrationService;

    @Test
    void apiRootReturnsApplicationInfo() throws Exception {
        mockMvc.perform(get("/api/v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("DukaanAI"))
                .andExpect(jsonPath("$.apiVersion").value("v1"));
    }

    @Test
    void registrationReturnsCreatedBusiness() throws Exception {
        UUID businessId = UUID.randomUUID();
        when(registrationService.register(any(BusinessRegistrationRequest.class)))
                .thenReturn(new BusinessRegistrationResponse(
                        businessId,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "DukaanAI Stores",
                        "DukaanAI",
                        "owner@example.com",
                        Instant.parse("2026-01-01T10:00:00Z")));

        mockMvc.perform(post("/api/v1/businesses/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "legalName": "DukaanAI Stores",
                                  "tradeName": "DukaanAI",
                                  "businessType": "retail",
                                  "ownerFullName": "Store Owner",
                                  "ownerEmail": "owner@example.com",
                                  "ownerPassword": "correct horse battery staple"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.businessId").value(businessId.toString()))
                .andExpect(jsonPath("$.ownerEmail").value("owner@example.com"))
                .andExpect(jsonPath("$.ownerPassword").doesNotExist());

        verify(registrationService).register(any(BusinessRegistrationRequest.class));
    }

    @Test
    void registrationRejectsInvalidInput() throws Exception {
        mockMvc.perform(post("/api/v1/businesses/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "legalName": "",
                                  "businessType": "retail",
                                  "ownerFullName": "Store Owner",
                                  "ownerEmail": "not-an-email",
                                  "ownerPassword": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.legalName").exists())
                .andExpect(jsonPath("$.errors.ownerEmail").exists())
                .andExpect(jsonPath("$.errors.ownerPassword").exists());
    }

    @Test
    void registrationReturnsConflictForExistingOwnerEmail() throws Exception {
        when(registrationService.register(any(BusinessRegistrationRequest.class)))
                .thenThrow(new BusinessEmailAlreadyRegisteredException());

        mockMvc.perform(post("/api/v1/businesses/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "legalName": "DukaanAI Stores",
                                  "businessType": "retail",
                                  "ownerFullName": "Store Owner",
                                  "ownerEmail": "owner@example.com",
                                  "ownerPassword": "correct horse battery staple"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Email already registered"));
    }

    @Test
    void registrationRejectsInvalidFinancialYearDate() throws Exception {
        mockMvc.perform(post("/api/v1/businesses/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "legalName": "DukaanAI Stores",
                                  "businessType": "retail",
                                  "ownerFullName": "Store Owner",
                                  "ownerEmail": "owner@example.com",
                                  "ownerPassword": "correct horse battery staple",
                                  "financialYearStartMonth": 2,
                                  "financialYearStartDay": 30
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.financialYearStartDateValid").exists());
    }
}
