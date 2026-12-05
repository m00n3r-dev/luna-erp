package com.luna_erp.app.platform.tenant.routing;

import com.luna_erp.app.platform.tenant.TenantRegistryService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Execution boundary that guarantees tenant context cleanup (roadmap P5-003).
 * The filter binds the resolved tenant for the request and, in a {@code
 * finally} block, removes the binding whether the chain succeeded or failed —
 * a pooled servlet thread can never serve the next request with a previous
 * customer's tenant still bound.
 *
 * <p>Resolution happens inside the chain (the strategy reads the request host
 * through {@link org.springframework.web.context.request.RequestContextHolder}),
 * so this filter only owns cleanup. It runs before the routing beans are ever
 * consulted; ordering relative to {@code CorrelationIdFilter} is
 * intentionally unspecified — the two touch different thread state.</p>
 */
@Component
@ConditionalOnBean(TenantRegistryService.class)
public class TenantContextFilter extends OncePerRequestFilter {

    private final TenantResolver tenantResolver;

    public TenantContextFilter(TenantResolver tenantResolver) {
        this.tenantResolver = tenantResolver;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        tenantResolver.resolveAndBind();
        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
