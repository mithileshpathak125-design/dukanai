package com.dukaanai.business.infrastructure;

import com.dukaanai.business.application.BusinessEmailAlreadyRegisteredException;
import com.dukaanai.business.application.PhoneAlreadyRegisteredException;
import com.dukaanai.business.domain.BusinessRegistration;
import com.dukaanai.business.domain.RegisteredBusiness;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BusinessRegistrationRepository {

    private final JdbcClient jdbcClient;

    public BusinessRegistrationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public RegisteredBusiness register(BusinessRegistration registration) {
        BusinessRow business = insertBusiness(registration);
        UUID ownerUserId = insertOwner(registration);
        insertOwnerMembership(business.id(), ownerUserId);
        UUID defaultBranchId = insertDefaultBranch(business.id(), registration.legalName());
        insertDefaultWarehouse(business.id(), defaultBranchId);
        insertDefaultUnits(business.id());
        insertDefaultAccounts(business.id());
        insertRegistrationAudit(business.id(), ownerUserId);
        return new RegisteredBusiness(
                business.id(),
                ownerUserId,
                defaultBranchId,
                registration.legalName(),
                registration.tradeName(),
                business.createdAt().toInstant());
    }

    private BusinessRow insertBusiness(BusinessRegistration registration) {
        return jdbcClient.sql("""
                        INSERT INTO businesses (
                            legal_name, trade_name, business_type, email, phone,
                            address_line1, address_line2, city, state_code, postal_code,
                            country_code, currency_code, time_zone, gst_registration_status,
                            gstin, financial_year_start_month, financial_year_start_day,
                            invoice_number_prefix
                        ) VALUES (
                            :legalName, :tradeName, :businessType, :email, :phone,
                            :addressLine1, :addressLine2, :city, :stateCode, :postalCode,
                            :countryCode, :currencyCode, :timeZone, :gstRegistrationStatus,
                            :gstin, :financialYearStartMonth, :financialYearStartDay,
                            :invoiceNumberPrefix
                        )
                        RETURNING id, created_at
                        """)
                .param("legalName", registration.legalName())
                .param("tradeName", registration.tradeName())
                .param("businessType", registration.businessType())
                .param("email", registration.email())
                .param("phone", registration.phone())
                .param("addressLine1", registration.addressLine1())
                .param("addressLine2", registration.addressLine2())
                .param("city", registration.city())
                .param("stateCode", registration.stateCode())
                .param("postalCode", registration.postalCode())
                .param("countryCode", registration.countryCode())
                .param("currencyCode", registration.currencyCode())
                .param("timeZone", registration.timeZone())
                .param("gstRegistrationStatus", registration.gstRegistrationStatus())
                .param("gstin", registration.gstin())
                .param("financialYearStartMonth", registration.financialYearStartMonth())
                .param("financialYearStartDay", registration.financialYearStartDay())
                .param("invoiceNumberPrefix", registration.invoiceNumberPrefix())
                .query((resultSet, rowNumber) -> new BusinessRow(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getObject("created_at", OffsetDateTime.class)))
                .single();
    }

    private UUID insertOwner(BusinessRegistration registration) {
        var inserted = jdbcClient.sql("""
                        INSERT INTO app_users (
                            email, email_normalized, phone, phone_normalized, password_hash, full_name
                        ) VALUES (
                            :email, :emailNormalized, :phone, :phoneNormalized, :passwordHash, :fullName
                        )
                        ON CONFLICT DO NOTHING
                        RETURNING id
                        """)
                .param("email", registration.ownerEmail())
                .param("emailNormalized", registration.ownerEmail())
                .param("phone", registration.phone())
                .param("phoneNormalized", registration.phone())
                .param("passwordHash", registration.passwordHash())
                .param("fullName", registration.ownerFullName())
                .query(UUID.class)
                .optional();
        if (inserted.isPresent()) {
            return inserted.get();
        }

        boolean emailExists = jdbcClient.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM app_users WHERE email_normalized = :email
                        )
                        """)
                .param("email", registration.ownerEmail())
                .query(Boolean.class)
                .single();
        if (emailExists) {
            throw new BusinessEmailAlreadyRegisteredException();
        }
        throw new PhoneAlreadyRegisteredException();
    }

    private void insertOwnerMembership(UUID businessId, UUID ownerUserId) {
        jdbcClient.sql("""
                        INSERT INTO business_memberships (business_id, user_id, role)
                        VALUES (:businessId, :userId, 'owner')
                        """)
                .param("businessId", businessId)
                .param("userId", ownerUserId)
                .update();
    }

    private UUID insertDefaultBranch(UUID businessId, String businessName) {
        return jdbcClient.sql("""
                        INSERT INTO branches (business_id, code, name, is_default)
                        VALUES (:businessId, 'MAIN', :name, TRUE)
                        RETURNING id
                        """)
                .param("businessId", businessId)
                .param("name", businessName)
                .query(UUID.class)
                .single();
    }

    private void insertDefaultWarehouse(UUID businessId, UUID branchId) {
        jdbcClient.sql("""
                        INSERT INTO warehouses (business_id, branch_id, name, is_default)
                        VALUES (:businessId, :branchId, 'Main warehouse', TRUE)
                        """)
                .param("businessId", businessId)
                .param("branchId", branchId)
                .update();
    }

    private void insertDefaultUnits(UUID businessId) {
        jdbcClient.sql("""
                        INSERT INTO units (business_id, name, abbreviation, decimal_places)
                        VALUES
                            (:businessId, 'Piece', 'pcs', 0),
                            (:businessId, 'Kilogram', 'kg', 3),
                            (:businessId, 'Litre', 'L', 3),
                            (:businessId, 'Service', 'service', 2)
                        """)
                .param("businessId", businessId)
                .update();
    }

    private void insertDefaultAccounts(UUID businessId) {
        jdbcClient.sql("""
                        INSERT INTO accounts (business_id, code, name, account_type, is_system)
                        VALUES
                            (:businessId, 'CASH', 'Cash', 'asset', TRUE),
                            (:businessId, 'BANK', 'Bank', 'asset', TRUE),
                            (:businessId, 'ACCOUNTS_RECEIVABLE', 'Accounts receivable', 'asset', TRUE),
                            (:businessId, 'INVENTORY', 'Inventory', 'asset', TRUE),
                            (:businessId, 'INPUT_TAX', 'Input tax', 'asset', TRUE),
                            (:businessId, 'SUPPLIER_ADVANCES', 'Supplier advances', 'asset', TRUE),
                            (:businessId, 'ACCOUNTS_PAYABLE', 'Accounts payable', 'liability', TRUE),
                            (:businessId, 'CUSTOMER_ADVANCES', 'Customer advances', 'liability', TRUE),
                            (:businessId, 'OUTPUT_TAX', 'Output tax', 'liability', TRUE),
                            (:businessId, 'SALES', 'Sales', 'income', TRUE),
                            (:businessId, 'PURCHASES', 'Purchases', 'expense', TRUE),
                            (:businessId, 'OTHER_EXPENSES', 'Other expenses', 'expense', TRUE)
                        """)
                .param("businessId", businessId)
                .update();
    }

    private void insertRegistrationAudit(UUID businessId, UUID ownerUserId) {
        jdbcClient.sql("""
                        INSERT INTO audit_logs (
                            business_id, actor_user_id, action, entity_type, entity_id, result
                        ) VALUES (
                            :businessId, :actorUserId, 'business.registered', 'business', :entityId, 'success'
                        )
                        """)
                .param("businessId", businessId)
                .param("actorUserId", ownerUserId)
                .param("entityId", businessId)
                .update();
    }

    private record BusinessRow(UUID id, OffsetDateTime createdAt) {
    }
}
