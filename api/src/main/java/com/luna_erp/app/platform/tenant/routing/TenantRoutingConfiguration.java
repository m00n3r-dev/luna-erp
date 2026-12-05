package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.TenantRegistryService;
import jakarta.servlet.http.HttpServletRequest;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;
import java.util.UUID;

/**
 * Production wiring for database-per-tenant routing (architecture decisions
 * §7; roadmap P5-002). Active only when the control-plane registry exists.
 *
 * <p>Wires the host-mapping resolution strategy from
 * {@code luna.tenant.resolution.host-mappings} configuration
 * ({@code host: tenant-uuid} entries; a leading dot marks a suffix rule), and
 * the routing {@link org.jooq.ConnectionProvider} whose
 * {@code acquire()} connects to the bound tenant's database. The tenant-routed
 * {@link DSLContext} is {@code @Primary}, so tenant repositories resolve to it
 * while the registry repository keeps its explicit control-plane context.
 * The control-plane {@code JooqConfiguration} bean is the fallback when
 * routing is not yet active (no registry), which keeps non-database contexts
 * starting safely.</p>
 */
@Configuration
@ConditionalOnBean(TenantRegistryService.class)
public class TenantRoutingConfiguration {

    /**
     * Host-mapping strategy over the current HTTP request's host. The servlet
     * request is read here — configuration, not the strategy — so the strategy
     * stays servlet-free. Outside a request (jobs, startup, scheduled work)
     * the supplier yields null and the strategy declines; resolution then
     * fails in the resolver rather than guessing a tenant.
     */
    @Bean
    public ConfiguredHostTenantResolutionStrategy configuredHostTenantResolutionStrategy(
            @Value("${luna.tenant.resolution.host-mappings:}") Map<String, UUID> hostMappings) {
        return ConfiguredHostTenantResolutionStrategy.forHostSupplier(
                TenantRoutingConfiguration::currentRequestHost, hostMappings);
    }

    private static String currentRequestHost() {
        if (RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String host = request.getServerName();
            return (host == null || host.isBlank()) ? null : host;
        }
        return null;
    }

    @Bean
    public TenantRoutingConnectionProvider tenantRoutingConnectionProvider(
            TenantRegistryService tenantRegistryService,
            @Value("${luna.tenant.database.url-template:jdbc:postgresql://localhost:5432/%s}") String urlTemplate,
            @Value("${luna.tenant.database.username:${CONTROL_DATABASE_USERNAME:}}") String username,
            @Value("${luna.tenant.database.password:${CONTROL_DATABASE_PASSWORD:}}") String password) {
        return new TenantRoutingConnectionProvider(
                tenantRegistryService::requireUsable, urlTemplate, username, password);
    }

    /**
     * The tenant-routed context: every {@code acquire()} connects to the
     * current tenant's database. {@code @Primary} so it wins for tenant
     * repositories; the control-plane context from {@code JooqConfiguration}
     * remains available for the registry.
     */
    @Bean
    @Primary
    public DSLContext tenantRoutingDslContext(TenantRoutingConnectionProvider connectionProvider) {
        return DSL.using(connectionProvider, SQLDialect.POSTGRES);
    }
}
