package com.nexusai.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;


import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RolesTest {

    @Test
    public void roleConstantsAreNotNullAndDistinct() {
        assertNotNull(Roles.USER, "Roles.USER should not be null");
        assertNotNull(Roles.ADMIN, "Roles.ADMIN should not be null");
        assertNotNull(Roles.AI_OPERATOR, "Roles.AI_OPERATOR should not be null");

        assertNotEquals(Roles.USER, Roles.ADMIN, "USER and ADMIN should be distinct");
        assertNotEquals(Roles.USER, Roles.AI_OPERATOR, "USER and AI_OPERATOR should be distinct");
        assertNotEquals(Roles.ADMIN, Roles.AI_OPERATOR, "ADMIN and AI_OPERATOR should be distinct");

        Set<String> roles = Set.of(Roles.USER, Roles.ADMIN, Roles.AI_OPERATOR);
        assertEquals(3, roles.size(), "All 3 roles should be unique");

        assertEquals("USER", Roles.USER);
        assertEquals("ADMIN", Roles.ADMIN);
        assertEquals("AI_OPERATOR", Roles.AI_OPERATOR);
    }

    @Test
    public void grantedAuthorityDefaultsStripsRolePrefix() {
        SecurityConfig.GrantedAuthorityDefaults defaults = new SecurityConfig.GrantedAuthorityDefaults("");

        assertEquals("", defaults.getRolePrefix());

        GrantedAuthority authorityWithPrefix = defaults.getAuthority("ROLE_ADMIN");
        assertNotNull(authorityWithPrefix);
        assertEquals("ADMIN", authorityWithPrefix.getAuthority());

        GrantedAuthority authorityWithoutPrefix = defaults.getAuthority("USER");
        assertNotNull(authorityWithoutPrefix);
        assertEquals("USER", authorityWithoutPrefix.getAuthority());

        GrantedAuthority authorityAiOperatorPrefix = defaults.getAuthority("ROLE_AI_OPERATOR");
        assertNotNull(authorityAiOperatorPrefix);
        assertEquals("AI_OPERATOR", authorityAiOperatorPrefix.getAuthority());
    }

    @Test
    public void grantedAuthorityDefaultsWithNullRole() {
        SecurityConfig.GrantedAuthorityDefaults defaults = new SecurityConfig.GrantedAuthorityDefaults("");

        GrantedAuthority authority = defaults.getAuthority(null);
        assertNotNull(authority);
        assertEquals("", authority.getAuthority());
    }

    @Test
    public void grantedAuthorityDefaultsWithCustomPrefix() {
        SecurityConfig.GrantedAuthorityDefaults defaults = new SecurityConfig.GrantedAuthorityDefaults("APP_");

        assertEquals("APP_", defaults.getRolePrefix());

        GrantedAuthority authority = defaults.getAuthority("ROLE_ADMIN");
        assertNotNull(authority);
        assertEquals("APP_ADMIN", authority.getAuthority());

        GrantedAuthority authorityNoStripping = defaults.getAuthority("USER");
        assertNotNull(authorityNoStripping);
        assertEquals("APP_USER", authorityNoStripping.getAuthority());
    }

    @Test
    public void roleConstantsAllUniqueSet() {
        Set<String> set = new HashSet<>();
        set.add(Roles.USER);
        set.add(Roles.ADMIN);
        set.add(Roles.AI_OPERATOR);
        assertEquals(3, set.size());
    }
}
