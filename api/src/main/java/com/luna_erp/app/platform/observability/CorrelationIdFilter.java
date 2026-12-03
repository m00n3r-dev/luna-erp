package com.luna_erp.app.platform.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String DEFAULT_CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String CORRELATION_ID_HEADER = DEFAULT_CORRELATION_ID_HEADER;
    public static final String CORRELATION_ID_MDC_KEY = "correlationId";

    private final String correlationIdHeader;
    private final Pattern allowedCorrelationIdPattern;

    public CorrelationIdFilter(
            @Value("${luna.observability.correlation-id-header:X-Correlation-ID}")
            String correlationIdHeader,
            @Value("${luna.security.allowed-correlation-id-pattern:^[A-Za-z0-9._:-]{1,128}$}")
            String allowedCorrelationIdPattern) {
        this.correlationIdHeader = correlationIdHeader;
        this.allowedCorrelationIdPattern = Pattern.compile(allowedCorrelationIdPattern);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String correlationId = resolveCorrelationId(request.getHeader(correlationIdHeader));
        MDC.put(CORRELATION_ID_MDC_KEY, correlationId);
        response.setHeader(correlationIdHeader, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(CORRELATION_ID_MDC_KEY);
        }
    }

    private String resolveCorrelationId(String requestedCorrelationId) {
        if (requestedCorrelationId != null && allowedCorrelationIdPattern.matcher(requestedCorrelationId).matches()) {
            return requestedCorrelationId;
        }
        return UUID.randomUUID().toString();
    }
}
