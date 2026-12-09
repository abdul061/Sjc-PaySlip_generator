package com.example.dbaseproject.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class AdminPasswordInterceptor implements HandlerInterceptor {

    public static final String ADMIN_PASSWORD_HEADER = "X-Admin-Password";

    @Value("${app.admin.password:changeme}")
    private String adminPassword;

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) throws IOException {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }

        String provided = request.getHeader(ADMIN_PASSWORD_HEADER);
        if (provided == null || !constantTimeEquals(provided, adminPassword)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"Unauthorized: invalid or missing X-Admin-Password header.\"}");
            return false;
        }

        return true;
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }
}
