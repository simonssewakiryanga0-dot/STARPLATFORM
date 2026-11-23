package com.starplatform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.common.response.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Validates JWT Bearer tokens, binds verified roles & permissions to SecurityContext,
 * enforces strict tenant-header anti-spoofing, and populates/clears TenantContext.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String INSTITUTION_HEADER = "X-Institution-ID";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(JwtService jwtService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (StringUtils.hasText(authHeader) && authHeader.startsWith(BEARER_PREFIX)) {
                String token = authHeader.substring(BEARER_PREFIX.length()).trim();
                StarPrincipal principal = jwtService.parseAccessToken(token);

                // Anti-spoofing guard: ordinary school users can NEVER override their institution via header
                String requestedInstitutionHeader = request.getHeader(INSTITUTION_HEADER);
                UUID effectiveInstitutionId = principal.institutionId();

                if (StringUtils.hasText(requestedInstitutionHeader)) {
                    UUID requestedId = parseUuidOrReject(requestedInstitutionHeader, response);
                    if (requestedId == null) {
                        return;
                    }
                    if (principal.superAdmin()) {
                        effectiveInstitutionId = requestedId;
                    } else if (!requestedId.equals(principal.institutionId())) {
                        writeError(
                                response,
                                HttpServletResponse.SC_FORBIDDEN,
                                "Cross-institution access denied",
                                "CROSS_TENANT_ACCESS_DENIED"
                        );
                        return;
                    }
                }

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(principal, null, principal.toAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);
                TenantContext.set(effectiveInstitutionId, principal.userId(), principal.superAdmin());
            }

            filterChain.doFilter(request, response);
        } catch (UnauthorizedException ex) {
            SecurityContextHolder.clearContext();
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, ex.getMessage(), ex.getErrorCode());
        } finally {
            TenantContext.clear();
        }
    }

    private UUID parseUuidOrReject(String value, HttpServletResponse response) throws IOException {
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            writeError(
                    response,
                    HttpServletResponse.SC_BAD_REQUEST,
                    "Invalid X-Institution-ID header format",
                    "INVALID_INSTITUTION_HEADER"
            );
            return null;
        }
    }

    private void writeError(HttpServletResponse response, int status, String message, String errorCode)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(message, errorCode));
    }
}
