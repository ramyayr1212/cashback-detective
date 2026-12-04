package com.cashbackdetective;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class WorkspaceAccounts {
    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final HttpSessionSecurityContextRepository sessions;
    private final boolean syntheticDemo;

    WorkspaceAccounts(JdbcClient db, PasswordEncoder passwords, HttpSessionSecurityContextRepository sessions,
                      Environment environment) {
        this.db = db;
        this.passwords = passwords;
        this.sessions = sessions;
        this.syntheticDemo = environment.acceptsProfiles(Profiles.of("synthetic-demo"));
    }

    boolean syntheticDemo() {
        return syntheticDemo;
    }

    static final class Principal extends User {
        final long version;
        final boolean demo;

        Principal(String login, String password, long version, boolean curator, boolean demo) {
            super(login, password, AuthorityUtils.createAuthorityList(
                    curator ? new String[]{"ROLE_CARDHOLDER", "ROLE_CURATOR"} : new String[]{"ROLE_CARDHOLDER"}));
            this.version = version;
            this.demo = demo;
        }
    }

    boolean current(Principal principal) {
        if (principal.demo != syntheticDemo) {
            return false;
        }
        return db.sql("""
                select exists(select 1 from account where login=:login and credential_version=:version
                      and case when :demo then demo_expires_at>now() else demo_expires_at is null end)
                """).param("login", principal.getUsername()).param("version", principal.version)
                .param("demo", principal.demo).query(Boolean.class).single();
    }

    void openDemo(String login, HttpServletRequest request, HttpServletResponse response) {
        var principal = new Principal(login, "unused", 0, false, true);
        open(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()), request, response);
    }

    void open(Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        request.getSession();
        request.changeSessionId();
        new HttpSessionCsrfTokenRepository().saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
    }

    static void invalidate(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    @Transactional
    public void changePassword(Principal principal, String oldPassword, String replacement) {
        if (principal.demo || syntheticDemo) {
            throw new ApiError(HttpStatus.FORBIDDEN, "DEMO_RESTRICTION");
        }
        if (replacement.length() < 16 || replacement.getBytes(StandardCharsets.UTF_8).length > 72
                || replacement.equals(oldPassword)) {
            throw ApiError.invalid("INVALID_NEW_PASSWORD");
        }
        var hash = db.sql("""
                select password_hash from account where login=:login and credential_version=:version for update
                """).param("login", principal.getUsername()).param("version", principal.version)
                .query(String.class).optional().orElse("");
        if (hash.isEmpty() || oldPassword.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(oldPassword, hash)) {
            throw new ApiError(HttpStatus.FORBIDDEN, "REAUTHENTICATION_REQUIRED");
        }
        db.sql("""
                update account set password_hash=:hash,credential_version=credential_version+1 where login=:login
                """).param("hash", passwords.encode(replacement)).param("login", principal.getUsername()).update();
        db.sql("""
                insert into audit_event(id,owner_id,subject_id,action)
                select :id,id,id,'PASSWORD_CHANGED' from account where login=:login
                """).param("id", UUID.randomUUID()).param("login", principal.getUsername()).update();
    }
}
