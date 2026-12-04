package com.cashbackdetective;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.bind.annotation.*;

@Configuration
class SessionSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(JdbcClient db, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(login -> db.sql("""
                select login,password_hash,curator,credential_version from account where login=:login and demo_expires_at is null
                """).param("login", login).query((rs, row) -> new WorkspaceAccounts.Principal(rs.getString("login"),
                    rs.getString("password_hash"), rs.getLong("credential_version"), rs.getBoolean("curator"), false))
                .optional().orElseThrow(() -> new UsernameNotFoundException("Invalid login")));
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    HttpSessionSecurityContextRepository sessionRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, HttpSessionSecurityContextRepository repository,
                                 ObjectMapper mapper, WorkspaceAccounts accounts, RequestBudgets budgets) throws Exception {
        return http
                .securityContext(context -> context.securityContextRepository(repository))
                .csrf(config -> config.csrfTokenRequestHandler(
                        new org.springframework.security.web.csrf.CsrfTokenRequestHandler() {
                            private final org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler delegate =
                                    new org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler();

                            @Override
                            public void handle(HttpServletRequest request, HttpServletResponse response,
                                               java.util.function.Supplier<CsrfToken> token) {
                                delegate.handle(request, response, token);
                            }
                            @Override
                            public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken token) {
                                return request.getHeader(token.getHeaderName()) == null ? null
                                        : delegate.resolveCsrfTokenValue(request, token);
                            }
                        }))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/session", "/healthz", "/", "/assets/**").permitAll()
                            .requestMatchers(HttpMethod.HEAD, "/", "/assets/**").permitAll()
                            .requestMatchers("/error").permitAll();
                    if (accounts.syntheticDemo()) {
                        var paths = PathPatternRequestMatcher.withDefaults();
                        auth.requestMatchers(HttpMethod.POST, "/api/v1/demo/start").permitAll()
                                .requestMatchers(HttpMethod.POST, "/api/v1/demo/reset", "/api/v1/demo/import",
                                        "/api/v1/demo/confirm", "/api/v1/complaint-drafts").authenticated()
                                .requestMatchers(paths.matcher(HttpMethod.POST, "/api/v1/cards/{card}/runs"),
                                        paths.matcher(HttpMethod.PUT, "/api/v1/cards/{card}/schedule")).authenticated()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/session").authenticated()
                                .requestMatchers(HttpMethod.GET, "/api/v1/**").authenticated()
                                .anyRequest().denyAll();
                    } else {
                        auth.requestMatchers("/api/v1/session").permitAll().anyRequest().authenticated();
                    }
                })
                .addFilterBefore(new RequestGuards.SessionVersion(accounts, mapper), AuthorizationFilter.class)
                .addFilterAfter(new RequestGuards.Intake(budgets, mapper, accounts.syntheticDemo()), AuthorizationFilter.class)
                .logout(logout -> logout.disable())
                .headers(headers -> headers.addHeaderWriter((request, response) -> {
                    String policy = "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'";
                    if (request.getRequestURI().equals(request.getContextPath() + "/")) {
                        policy += "; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'";
                    }
                    response.setHeader("Content-Security-Policy", policy);
                }))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) ->
                                RequestGuards.problem(mapper, request, response, HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED"))
                        .accessDeniedHandler((request, response, error) ->
                                RequestGuards.problem(mapper, request, response, HttpStatus.FORBIDDEN,
                                        accounts.syntheticDemo() ? "DEMO_RESTRICTION" : "ACCESS_DENIED")))
                .build();
    }

    @Bean
    @Profile("local & !synthetic-demo")
    ApplicationRunner localAccount(JdbcClient db, PasswordEncoder encoder,
                                    @Value("${cashback.local-login}") String login,
                                    @Value("${cashback.local-password}") String password,
                                    @Value("${cashback.local-curator:false}") boolean curator,
                                    @Value("${server.address}") java.net.InetAddress address) {
        return args -> {
            if (!address.isLoopbackAddress()) {
                throw new IllegalStateException("Local profile requires a loopback server address");
            }
            if (login.isBlank() && password.isBlank()) {
                return;
            }
            if (!login.matches("[a-zA-Z0-9_.-]{3,80}") || password.length() < 16 ||
                    password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException("Invalid local account configuration");
            }
            db.sql("insert into account(id, login, password_hash, curator) values (:id,:login,:hash,:curator) on conflict (login) do update set curator=excluded.curator")
                    .param("id", UUID.randomUUID()).param("login", login).param("hash", encoder.encode(password)).param("curator", curator).update();
        };
    }
}

@RestController
@RequestMapping("/api/v1/session")
class SessionApi {
    record Credentials(@NotBlank @Size(max = 100) String login, @NotBlank @Size(max = 72) String password) {}

    record PasswordChange(@NotBlank @Size(max = 72) String currentPassword,
                          @NotBlank @Size(max = 72) String newPassword) {}

    private final AuthenticationManager manager;
    private final WorkspaceAccounts accounts;
    private final RequestBudgets budgets;

    SessionApi(AuthenticationManager manager, WorkspaceAccounts accounts, RequestBudgets budgets) {
        this.manager = manager;
        this.accounts = accounts;
        this.budgets = budgets;
    }

    @GetMapping
    Map<String, Object> state(Authentication user, CsrfToken token) {
        return Map.of("authenticated", user != null, "actions", user == null ? List.of("SIGN_IN") : List.of("SIGN_OUT"),
                "csrfToken", token.getToken(), "csrfHeader", token.getHeaderName(), "syntheticDemo", accounts.syntheticDemo(),
                "canCurate", user != null && user.getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("ROLE_CURATOR")));
    }

    @PostMapping
    Map<String, Object> login(@RequestBody @Valid Credentials credentials, HttpServletRequest request,
                              HttpServletResponse response) {
        budgets.login(request.getRemoteAddr(), credentials.login());
        if (credentials.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ApiError(HttpStatus.UNAUTHORIZED, "INVALID_LOGIN");
        }
        try {
            var auth = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    credentials.login(), credentials.password()));
            accounts.open(auth, request, response);
            return Map.of("authenticated", true, "login", auth.getName());
        } catch (AuthenticationException ex) {
            throw new ApiError(HttpStatus.UNAUTHORIZED, "INVALID_LOGIN");
        }
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(Authentication user, @RequestBody @Valid PasswordChange input, HttpServletRequest request) {
        budgets.login(request.getRemoteAddr(), user.getName());
        accounts.changePassword((WorkspaceAccounts.Principal) user.getPrincipal(), input.currentPassword(), input.newPassword());
        WorkspaceAccounts.invalidate(request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        WorkspaceAccounts.invalidate(request);
    }
}
