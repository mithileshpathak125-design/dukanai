package com.dukaanai.business.api;

import com.dukaanai.business.api.dto.BusinessRegistrationRequest;
import com.dukaanai.business.api.dto.BusinessRegistrationResponse;
import com.dukaanai.business.application.BusinessRegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/businesses")
public class BusinessRegistrationController {

    private final BusinessRegistrationService registrationService;

    public BusinessRegistrationController(BusinessRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @PostMapping("/register")
    public ResponseEntity<BusinessRegistrationResponse> register(
            @Valid @RequestBody BusinessRegistrationRequest request) {
        BusinessRegistrationResponse response = registrationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
