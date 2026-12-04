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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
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
                select login, password_hash, curator from account where login = :login
                """).param("login", login).query((rs, row) -> User.withUsername(rs.getString("login"))
                    .password(rs.getString("password_hash")).roles(rs.getBoolean("curator") ? new String[]{"CARDHOLDER","CURATOR"} : new String[]{"CARDHOLDER"}).build())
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
                                 ObjectMapper mapper) throws Exception {
        return http
                .securityContext(context -> context.securityContextRepository(repository))
                .authorizeHttpRequests(auth -> auth.requestMatchers("/api/v1/session", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/assets/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/", "/assets/**").permitAll()
                        .anyRequest().authenticated())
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
                                writeProblem(response, request, mapper, HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED"))
                        .accessDeniedHandler((request, response, error) ->
                                writeProblem(response, request, mapper, HttpStatus.FORBIDDEN, "ACCESS_DENIED")))
                .build();
    }

    private static void writeProblem(HttpServletResponse response, HttpServletRequest request, ObjectMapper mapper,
                                     HttpStatus status, String code) throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        mapper.writeValue(response.getOutputStream(), ApiExceptionAdvice.problem(status, code, request));
    }

    @Bean
    @Profile("local")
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

    private final AuthenticationManager manager;
    private final HttpSessionSecurityContextRepository sessions;
    private final org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository csrf =
            new org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository();

    SessionApi(AuthenticationManager manager, HttpSessionSecurityContextRepository sessions) {
        this.manager = manager;
        this.sessions = sessions;
    }

    @GetMapping
    Map<String, Object> state(Authentication user, CsrfToken token) {
        return Map.of("authenticated", user != null, "actions", user == null ? List.of("SIGN_IN") : List.of("SIGN_OUT"),
                "csrfToken", token.getToken(), "csrfHeader", token.getHeaderName(),
                "canCurate", user != null && user.getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("ROLE_CURATOR")));
    }

    @PostMapping
    Map<String, Object> login(@RequestBody @Valid Credentials credentials, HttpServletRequest request,
                              HttpServletResponse response) {
        if (credentials.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ApiError(HttpStatus.UNAUTHORIZED, "INVALID_LOGIN");
        }
        try {
            var auth = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                    credentials.login(), credentials.password()));
            request.getSession();
            request.changeSessionId();
            csrf.saveToken(null, request, response);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(auth);
            SecurityContextHolder.setContext(context);
            sessions.saveContext(context, request, response);
            return Map.of("authenticated", true, "login", auth.getName());
        } catch (AuthenticationException ex) {
            throw new ApiError(HttpStatus.UNAUTHORIZED, "INVALID_LOGIN");
        }
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
