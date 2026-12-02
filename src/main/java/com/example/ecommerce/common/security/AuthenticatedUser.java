package com.example.ecommerce.common.security;

import com.example.ecommerce.user.model.UserRole;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

@Getter
public class AuthenticatedUser implements UserDetails {

    private final String userId;
    private final String email;
    private final UserRole role;

    public AuthenticatedUser(String userId, String email, UserRole role) {
        this.userId = userId;
        this.email = email;
        this.role = role;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    /**
     * True when this user is the owner of a resource or an ADMIN.
     * Used by services to prevent IDOR (reading/modifying other users' data).
     */
    public boolean canAccess(String ownerUserId) {
        return isAdmin() || (userId != null && userId.equals(ownerUserId));
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return email;
    }
}
