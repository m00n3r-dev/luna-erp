package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.TenantRecord;
import org.jooq.ConnectionProvider;
import org.jooq.exception.DataAccessException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

/**
 * jOOQ {@link ConnectionProvider} implementing database-per-tenant routing
 * (architecture decisions §7; roadmap P5-002). Every
 * {@link #acquire()} reads the tenant bound to {@link TenantContext}, derives
 * the physical database name server-side from the control-plane record, and
 * opens a connection to that database only.
 *
 * <p>Rejections happen before any connection is opened: no bound tenant, or a
 * tenant record that is not usable (missing, disabled, failed provisioning),
 * fails the operation. jOOQ closes the returned connection after the query,
 * so connections live for one routed operation, not per thread. Credentials
 * come from {@code luna.tenant.database.*} configuration and are never
 * logged.</p>
 */
public class TenantRoutingConnectionProvider implements ConnectionProvider {

    private final TenantRecordProvider tenantRecordProvider;
    private final String tenantJdbcUrlTemplate;
    private final String tenantUsername;
    private final String tenantPassword;

    public TenantRoutingConnectionProvider(
            TenantRecordProvider tenantRecordProvider,
            String tenantJdbcUrlTemplate,
            String tenantUsername,
            String tenantPassword) {
        this.tenantRecordProvider = tenantRecordProvider;
        this.tenantJdbcUrlTemplate = tenantJdbcUrlTemplate;
        this.tenantUsername = tenantUsername;
        this.tenantPassword = tenantPassword;
    }

    @Override
    public Connection acquire() throws DataAccessException {
        UUID tenantId = TenantContext.currentTenantId();
        if (tenantId == null) {
            throw new TenantResolutionException(
                    "No tenant context bound: refusing to open a connection to any database");
        }
        TenantRecord tenant = tenantRecordProvider.requireUsableTenant(tenantId);
        String databaseName = TenantDatabaseNames.derive(tenant.databaseReference());
        try {
            return DriverManager.getConnection(
                    tenantJdbcUrl(databaseName), connectionProperties());
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Tenant database connection failed for tenant " + tenantId, e);
        }
    }

    @Override
    public void release(Connection connection) {
        try {
            if (connection != null) {
                connection.close();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Failed to close tenant connection", e);
        }
    }

    private String tenantJdbcUrl(String databaseName) {
        return String.format(tenantJdbcUrlTemplate, databaseName);
    }

    private Properties connectionProperties() {
        Properties properties = new Properties();
        properties.setProperty("user", tenantUsername);
        properties.setProperty("password", tenantPassword);
        return properties;
    }

    /** Control-plane lookup of the current tenant, usable-only. */
    public interface TenantRecordProvider {

        /** Returns the usable tenant record or throws. */
        TenantRecord requireUsableTenant(UUID tenantId);
    }
}
