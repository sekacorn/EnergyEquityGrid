package com.energy.integrator;

import com.energy.integrator.model.CommunityDataRepository;
import com.energy.integrator.model.EnergyDataRepository;
import com.energy.integrator.model.InfrastructureDataRepository;
import com.energy.integrator.websocket.RoomTickets;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
        "spring.flyway.enabled=false", "server.address=127.0.0.1",
        "jwt.secret=" + CollaborationAccessTest.SECRET,
        "app.cors.allowed-origins=" + CollaborationAccessTest.ORIGIN
})
class CollaborationAccessTest {
    static final String SECRET = "test-only-00000000000000000000000000000000000000000000000000000000000";
    static final String ORIGIN = "http://localhost:3000";
    @MockBean CommunityDataRepository communities;
    @MockBean EnergyDataRepository energies;
    @MockBean InfrastructureDataRepository infrastructure;
    @LocalServerPort int port;
    @Autowired RoomTickets tickets;
    @Autowired ObjectMapper mapper;
    final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> request(String path, int account) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/collaboration/" + path))
                .header("Origin", ORIGIN);
        if (account > 0) {
            var claims = new JWTClaimsSet.Builder().claim("userId", account).claim("roles", List.of("USER"))
                    .claim("type", "access").expirationTime(Date.from(Instant.now().plusSeconds(60))).build();
            var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), claims);
            token.sign(new MACSigner(SECRET));
            request.header("Authorization", "Bearer " + token.serialize());
        }
        if (path.equals("tickets")) request.POST(HttpRequest.BodyPublishers.noBody());
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String ticket(int account) throws Exception {
        var response = request("tickets", account);
        assertEquals(200, response.statusCode());
        return mapper.readTree(response.body()).get("ticket").textValue();
    }

    static class Inbox implements WebSocket.Listener {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence message, boolean last) {
            messages.add(message.toString());
            socket.request(1);
            return null;
        }

        String next() throws InterruptedException {
            String message = messages.poll(4, TimeUnit.SECONDS);
            assertNotNull(message);
            return message;
        }
    }

    private WebSocket open(String ticket, Inbox listener) throws Exception {
        return client.newWebSocketBuilder().header("Origin", ORIGIN).subprotocols("eeg.v1", "ticket." + ticket)
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/collaborate"), listener)
                .get(5, TimeUnit.SECONDS);
    }

    @Test
    void sameRoomNameDoesNotShareUpdatesAcrossAccounts() throws Exception {
        assertTrue(request("tickets", 0).statusCode() >= 400);
        String credential = ticket(41);
        Inbox a = new Inbox(), b = new Inbox();
        WebSocket first = open(credential, a);
        WebSocket second = open(ticket(42), b);
        try {
            assertEquals("eeg.v1", first.getSubprotocol());
            assertThrows(ExecutionException.class, () -> open(credential, new Inbox()));
            String join = "{\"type\":\"join\",\"room\":\"grid\",\"displayName\":\"Untrusted\"}";
            first.sendText(join, true).join();
            second.sendText(join, true).join();
            assertFalse(a.next().contains("Untrusted"));
            assertFalse(b.next().contains("Untrusted"));
            first.sendText("{\"type\":\"annotation\",\"content\":\"private-fixture\"}", true).join();
            assertTrue(a.next().contains("private-fixture"));
            assertTrue(request("rooms/grid", 41).body().contains("private-fixture"));
            var other = request("rooms/grid", 42);
            assertEquals(200, other.statusCode());
            assertFalse(other.body().contains("private-fixture"));
            assertNull(b.messages.poll(200, TimeUnit.MILLISECONDS));
        } finally {
            first.abort();
            second.abort();
        }
    }

    @Test
    void ticketRequiresCurrentAccessAndAnAllowedOrigin() {
        var auth = new TestingAuthenticationToken("account:1", null, "ROLE_USER");
        auth.setDetails(Instant.now().minusSeconds(5));
        assertThrows(ResponseStatusException.class, () -> tickets.issue(auth, ORIGIN));
        auth.setDetails(Instant.now().plusSeconds(60));
        assertThrows(ResponseStatusException.class, () -> tickets.issue(auth, "https://untrusted.invalid"));
    }
}
