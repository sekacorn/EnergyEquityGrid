package com.energy.integrator.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import io.jsonwebtoken.JwtParser;
import java.util.Set;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtParser parser;
    private static final Set<String> ROLES = Set.of("USER", "ADMIN", "MODERATOR", "ENTERPRISE");

    public JwtAuthFilter(@Value("${jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 64) throw new IllegalStateException("JWT_SECRET must be at least 64 bytes");
        parser = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(bytes)).require("type", "access").build();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = parser.parseSignedClaims(header.substring(7)).getPayload();
                Long userId = claims.get("userId", Long.class);
                List<?> roles = claims.get("roles", List.class);
                if (userId == null || userId <= 0 || claims.getExpiration() == null ||
                        roles == null || roles.isEmpty() ||
                        roles.stream().anyMatch(role -> !(role instanceof String) || !ROLES.contains(role))) {
                    throw new IllegalArgumentException("Invalid access claims");
                }
                var authorities = roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                // Persist a stable internal reference instead of a login name or email on each upload.
                var auth = new UsernamePasswordAuthenticationToken("account:" + userId, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | IllegalArgumentException ignored) {
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
