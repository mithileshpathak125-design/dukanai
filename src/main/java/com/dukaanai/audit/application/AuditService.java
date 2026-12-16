package com.dukaanai.audit.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final JdbcClient jdbcClient;

    public AuditService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Transactional(readOnly = true)
    public List<AuditLog> list(UUID businessId) {
        return jdbcClient.sql("""
                        SELECT l.id, l.actor_user_id, u.full_name AS actor_name, l.action,
                               l.entity_type, l.entity_id, l.result, l.correlation_id,
                               l.details::text AS details, l.created_at
                        FROM audit_logs l
                        LEFT JOIN app_users u ON u.id = l.actor_user_id
                        WHERE l.business_id = :businessId
                        ORDER BY l.created_at DESC, l.id DESC
                        LIMIT 500
                        """)
                .param("businessId", businessId)
                .query((rs, row) -> new AuditLog(
                        rs.getObject("id", UUID.class),
                        rs.getObject("actor_user_id", UUID.class),
                        rs.getString("actor_name"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("result"),
                        rs.getString("correlation_id"),
                        rs.getString("details"),
                        rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    public record AuditLog(
            UUID id,
            UUID actorUserId,
            String actorName,
            String action,
            String entityType,
            UUID entityId,
            String result,
            String correlationId,
            String details,
            OffsetDateTime createdAt) {
    }
}
