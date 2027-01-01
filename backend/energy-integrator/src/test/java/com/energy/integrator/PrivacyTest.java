package com.energy.integrator;

import com.energy.integrator.config.JwtAuthFilter;
import com.energy.integrator.controller.DataIntegrationController;
import com.energy.integrator.model.*;
import com.energy.integrator.service.AiGatewayService;
import com.energy.integrator.service.DataIntegrationService;
import com.energy.integrator.utils.DataParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.*;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class PrivacyTest {
    private static final String PRIVATE = "resident@example.org";

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void onlyAccessTokensSupplyAnInternalUploaderId() throws Exception {
        String secret = UUID.randomUUID().toString() + UUID.randomUUID();
        var filter = new JwtAuthFilter(secret);
        for (String type : List.of("access", "refresh")) {
            String token = signedToken(secret, JWSAlgorithm.HS512, type, 42L, List.of("USER"),
                    new Date(System.currentTimeMillis() + 60000));
            var request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer " + token);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) ->
                    assertEquals("account:42", SecurityContextHolder.getContext().getAuthentication().getName()));
            assertEquals("access".equals(type) ? 200 : 401, response.getStatus());
        }
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    private String signedToken(String secret, JWSAlgorithm algorithm, String type, Object id,
                               List<String> roles, Date expiry) throws Exception {
        var claims = new JWTClaimsSet.Builder().subject(PRIVATE).claim("userId", id)
                .claim("roles", roles).claim("type", type);
        if (expiry != null) claims.expirationTime(expiry);
        var token = new SignedJWT(new JWSHeader(algorithm), claims.build());
        token.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return token.serialize();
    }

    @Test
    void rejectsWrongKeyAlgorithmIdentityRolesOrExpiry() throws Exception {
        String secret = UUID.randomUUID().toString() + UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> new JwtAuthFilter(secret.substring(0, 63)));
        var filter = new JwtAuthFilter(secret);
        var future = new Date(System.currentTimeMillis() + 60000);
        var past = new Date(System.currentTimeMillis() - 2000);
        var roles = List.of("USER");
        var hs512 = JWSAlgorithm.HS512;
        for (String token : List.of(
                signedToken(secret + "x", hs512, "access", 42L, roles, future),
                signedToken(secret, JWSAlgorithm.HS256, "access", 42L, roles, future),
                signedToken(secret, hs512, "access", "42", roles, future),
                signedToken(secret, hs512, "access", 42.5, roles, future),
                signedToken(secret, hs512, "access", 42L, List.of("UNKNOWN"), future),
                signedToken(secret, hs512, "access", 42L, roles, null),
                signedToken(secret, hs512, "access", 42L, roles, past))) {
            var request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer " + token);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> fail("Invalid token reached the endpoint"));
            assertEquals(401, response.getStatus());
            assertNull(SecurityContextHolder.getContext().getAuthentication());
        }
    }

    @Test
    void arbitraryPropertiesAndOwnerNamesStayOutOfStorageAndResponses() throws Exception {
        var parser = new DataParser();
        String json = """
            {"type":"FeatureCollection","features":[{"geometry":{"coordinates":[12,25]},
              "properties":{"name":"Community","email":"resident@example.org"}}]}
            """;
        var file = new MockMultipartFile("file", json.getBytes(StandardCharsets.UTF_8));
        CommunityData community = parser.parseCommunityData(file, "geojson", PRIVATE).get(0);
        assertNull(community.getGeojsonData());
        assertEquals("Community", community.getCommunityName());
        String csv = "infrastructureType,latitude,longitude,owner\ngrid,20,10," + PRIVATE;
        var infrastructure = parser.parseInfrastructureData(
                new MockMultipartFile("file", csv.getBytes(StandardCharsets.UTF_8)), "csv", PRIVATE).get(0);
        assertNull(infrastructure.getOwner());
        // Older database records can still contain raw properties and owner names.
        community.setGeojsonData(PRIVATE);
        infrastructure.setOwner(PRIVATE);
        infrastructure.setMetadata(PRIVATE);
        EnergyData energy = new EnergyData();
        energy.setUploadedBy(PRIVATE);
        energy.setMetadata(PRIVATE);
        String body = new ObjectMapper().writeValueAsString(List.of(community, infrastructure, energy));
        assertFalse(body.contains(PRIVATE));
        assertTrue(body.contains("Community"));
    }

    @Test
    void badUploadsDoNotEchoFileContents(CapturedOutput output) throws Exception {
        var service = new DataIntegrationService();
        ReflectionTestUtils.setField(service, "dataParser", new DataParser());
        var controller = new DataIntegrationController();
        ReflectionTestUtils.setField(controller, "dataIntegrationService", service);
        var caller = new TestingAuthenticationToken(PRIVATE, null);
        String csv = "source,energyType,latitude,longitude\nwind,wind," + PRIVATE + ",1";
        var badCsv = new MockMultipartFile("file", "data.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        var badJson = new MockMultipartFile("file", "data.json", "application/json", PRIVATE.getBytes(StandardCharsets.UTF_8));
        for (var response : List.of(controller.uploadEnergyData(badCsv, caller),
                controller.uploadInfrastructureData(badJson, caller), controller.uploadCommunityData(badJson, caller))) {
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertFalse(response.getBody().toString().contains(PRIVATE));
        }
        assertFalse(output.getAll().contains(PRIVATE));
    }

    @Test
    void gatewayDoesNotReturnUpstreamErrorDetails() {
        var http = mock(RestTemplate.class);
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad input",
                        PRIVATE.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
        var service = new AiGatewayService();
        ReflectionTestUtils.setField(service, "restTemplate", http);
        var response = service.query(Map.of());
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse(response.getBody().contains(PRIVATE));
        assertEquals("no-store", response.getHeaders().getCacheControl());
    }
}
