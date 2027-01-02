package com.energy.integrator.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final NimbusJwtDecoder decoder;
    private static final Set<String> ROLES = Set.of("USER", "ADMIN", "MODERATOR", "ENTERPRISE");

    public JwtAuthFilter(@Value("${jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || bytes.length < 64) {
            throw new IllegalStateException("JWT_SECRET must be at least 64 UTF-8 bytes");
        }
        var key = new SecretKeySpec(bytes, "HmacSHA512");
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS512).build();
        decoder.setJwtValidator(new JwtTimestampValidator(Duration.ZERO));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Jwt claims = decoder.decode(header.substring(7));
                Object userId = claims.getClaim("userId");
                if (!"access".equals(claims.getClaim("type")) || claims.getExpiresAt() == null ||
                        !(userId instanceof Long || userId instanceof Integer) ||
                        ((Number) userId).longValue() <= 0 ||
                        !(claims.getClaim("roles") instanceof List<?> roles) || roles.isEmpty() ||
                        roles.stream().anyMatch(role -> !(role instanceof String) || !ROLES.contains(role))) {
                    throw new IllegalArgumentException("Invalid access claims");
                }
                var authorities = roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                // Persist a stable internal reference instead of a login name or email on each upload.
                var auth = new UsernamePasswordAuthenticationToken("account:" + userId, null, authorities);
                auth.setDetails(claims.getExpiresAt());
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
