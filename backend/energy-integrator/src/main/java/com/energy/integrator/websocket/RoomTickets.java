package com.energy.integrator.websocket;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Browser upgrades present a one-time random credential, never the access token. */
@Component
public class RoomTickets implements HandshakeInterceptor {
    static final String PROTOCOL = "eeg.v1";
    static final String GRANT = RoomTickets.class.getName() + ".grant";
    private static final int TTL_SECONDS = 30;
    private final Set<String> origins;
    private final Map<String, Pending> pending = new HashMap<>();
    private final SecureRandom random = new SecureRandom();

    public RoomTickets(@Value("${app.cors.allowed-origins:http://localhost:3000}") String allowed) {
        origins = Arrays.stream(allowed.split(",")).map(String::trim)
                .filter(origin -> origin.startsWith("https://") || origin.startsWith("http://"))
                .collect(Collectors.toUnmodifiableSet());
    }

    public record Ticket(String ticket, int expiresInSeconds) {
        @Override public String toString() { return "Ticket[redacted]"; }
    }
    record Grant(String account, Instant expiry) {}
    private record Pending(Grant grant, String origin, Instant expiry) {}

    @Scheduled(fixedDelay = 30000)
    public synchronized void prune() {
        Instant now = Instant.now();
        pending.values().removeIf(p -> !p.expiry().isAfter(now) || !p.grant().expiry().isAfter(now));
    }

    public synchronized Ticket issue(Authentication auth, String origin) {
        if (auth == null || !auth.isAuthenticated() || !auth.getName().matches("account:[1-9][0-9]*")
                || !(auth.getDetails() instanceof Instant expiry) || !expiry.isAfter(Instant.now())
                || origin == null || !origins.contains(origin)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        prune();
        if (pending.size() >= 4096) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        pending.put(ticket, new Pending(new Grant(auth.getName(), expiry), origin, Instant.now().plusSeconds(TTL_SECONDS)));
        return new Ticket(ticket, TTL_SECONDS);
    }

    @Override
    public synchronized boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                              WebSocketHandler handler, Map<String, Object> attributes) {
        var headers = request.getHeaders();
        List<String> protocols = headers.getValuesAsList("Sec-WebSocket-Protocol");
        if (request.getURI().getRawQuery() == null && "websocket".equalsIgnoreCase(headers.getUpgrade())
                && protocols.size() == 2 && PROTOCOL.equals(protocols.get(0))
                && protocols.get(1).matches("ticket\\.[A-Za-z0-9_-]{43}")) {
            Pending item = pending.remove(protocols.get(1).substring(7));
            Instant now = Instant.now();
            if (item != null && item.expiry().isAfter(now) && item.grant().expiry().isAfter(now)
                    && List.of(item.origin()).equals(headers.get("Origin"))) {
                attributes.put(GRANT, item.grant());
                return true;
            }
        }
        response.setStatusCode(HttpStatus.FORBIDDEN);
        return false;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {}
}
