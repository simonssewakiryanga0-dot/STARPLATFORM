package com.starplatform.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable authenticated user principal stored in Spring SecurityContext.
 */
public record StarPrincipal(
        UUID userId,
        String email,
        String firstName,
        String lastName,
        UUID institutionId,
        boolean superAdmin,
        List<String> roles,
        List<String> permissions,
        UUID sessionId
) {

    public Collection<? extends GrantedAuthority> toAuthorities() {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        if (roles != null) {
            for (String role : roles) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }
        if (permissions != null) {
            for (String permission : permissions) {
                authorities.add(new SimpleGrantedAuthority(permission));
            }
        }
        return authorities;
    }
}
