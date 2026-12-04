package com.cashbackdetective;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class RequestGuards {
    private RequestGuards() {}

    static final class SessionVersion extends OncePerRequestFilter {
        private final WorkspaceAccounts accounts;
        private final ObjectMapper mapper;

        SessionVersion(WorkspaceAccounts accounts, ObjectMapper mapper) {
            this.accounts = accounts;
            this.mapper = mapper;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !request.getRequestURI().startsWith(request.getContextPath() + "/api/v1/");
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof WorkspaceAccounts.Principal principal) {
                try {
                    if (!accounts.current(principal)) {
                        WorkspaceAccounts.invalidate(request);
                        problem(mapper, request, response, HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED");
                        return;
                    }
                } catch (DataAccessException failure) {
                    problem(mapper, request, response, HttpStatus.SERVICE_UNAVAILABLE, "DATA_UNAVAILABLE");
                    return;
                }
            }
            chain.doFilter(request, response);
        }
    }

    static final class Intake extends OncePerRequestFilter {
        private static final int MAX_JSON_BYTES = 65_536;
        private final RequestBudgets budgets;
        private final ObjectMapper mapper;
        private final boolean syntheticDemo;

        Intake(RequestBudgets budgets, ObjectMapper mapper, boolean syntheticDemo) {
            this.budgets = budgets;
            this.syntheticDemo = syntheticDemo;
            this.mapper = mapper;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws IOException, ServletException {
            String contentType = request.getContentType() == null ? "" : request.getContentType()
                    .split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            if (contentType.startsWith("multipart/")) {
                if (syntheticDemo) {
                    problem(mapper, request, response, HttpStatus.FORBIDDEN, "DEMO_RESTRICTION");
                    return;
                }
                var auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null) {
                    try {
                        budgets.upload(auth.getName());
                    } catch (ApiError error) {
                        problem(mapper, request, response, error.status, error.code);
                        return;
                    }
                }
            }
            if (contentType.equals("application/json") || contentType.endsWith("+json")) {
                if (request.getContentLengthLong() > MAX_JSON_BYTES) {
                    problem(mapper, request, response, HttpStatus.PAYLOAD_TOO_LARGE, "REQUEST_TOO_LARGE");
                    return;
                }
                byte[] bytes = request.getInputStream().readNBytes(MAX_JSON_BYTES + 1);
                if (bytes.length > MAX_JSON_BYTES) {
                    problem(mapper, request, response, HttpStatus.PAYLOAD_TOO_LARGE, "REQUEST_TOO_LARGE");
                    return;
                }
                chain.doFilter(new JsonBody(request, bytes), response);
                return;
            }
            chain.doFilter(request, response);
        }
    }

    private static final class JsonBody extends HttpServletRequestWrapper {
        private final ServletInputStream body;

        JsonBody(HttpServletRequest request, byte[] bytes) {
            super(request);
            var input = new ByteArrayInputStream(bytes);
            body = new ServletInputStream() {
                @Override public int read() { return input.read(); }
                @Override public int read(byte[] buffer, int offset, int length) { return input.read(buffer, offset, length); }
                @Override public boolean isFinished() { return input.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
            };
        }

        @Override public ServletInputStream getInputStream() { return body; }
        @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8)); }
    }

    static void problem(ObjectMapper mapper, HttpServletRequest request, HttpServletResponse response,
                        HttpStatus status, String code) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        if (status == HttpStatus.TOO_MANY_REQUESTS) {
            response.setHeader("Retry-After", "60");
        }
        mapper.writeValue(response.getOutputStream(), ApiExceptionAdvice.problem(status, code, request));
    }
}
