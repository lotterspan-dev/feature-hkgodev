package com.shopflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.shopflow.identity.LocalMariaDbConfiguration;

/** T10 trên MariaDB thật: FR-01, token ký bằng khóa lạ bị từ chối (hết hạn do JwtTimestampValidator chuẩn của Spring kiểm), JWKS, FR-17 (bootstrap chạy lại, LAST_ADMIN). */
@SpringBootTest(properties = {"bootstrap-admin.email=Root@Shop.Local", "bootstrap-admin.password=12345678"})
@AutoConfigureMockMvc
@Import(LocalMariaDbConfiguration.class)
class IdentityIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired JwtDecoder decoder;
    @Autowired AdminBootstrap bootstrap;

    @Test
    void fr01RegisterLoginMeAndSameErrorForWrongEmailOrPassword() throws Exception {
        String email = "khach-" + UUID.randomUUID() + "@shop.local";
        register(email, "matkhau123").andExpect(status().isCreated()).andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));
        register(email.toUpperCase(), "matkhau123").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        String token = login(email, "matkhau123");
        var jwt = decoder.decode(token);
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("CUSTOMER");
        assertThat(jwt.getIssuer().toString()).isEqualTo("https://identity.shopflow.local");
        assertThat(jwt.getExpiresAt()).isBetween(Instant.now().plusSeconds(1790), Instant.now().plusSeconds(1810));
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));

        String wrongPassword = loginRaw(email, "sai-mat-khau").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String wrongEmail = loginRaw("khong-co-" + email, "matkhau123").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<String>read(wrongPassword, "$.detail")).isEqualTo(JsonPath.read(wrongEmail, "$.detail"));
        assertThat(wrongPassword).doesNotContain("matkhau123", "sai-mat-khau");

        mvc.perform(get("/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    @Test
    void foreignSignedTokenIsRejected() throws Exception {
        RSAKey foreign = new RSAKeyGenerator(2048).keyID("x").generate();
        String forged = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(foreign))).encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).keyId("x").build(),
                JwtClaimsSet.builder().issuer("https://identity.shopflow.local").subject(UUID.randomUUID().toString())
                        .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).claim("roles", List.of("ADMIN"))
                        .build())).getTokenValue();
        assertThatThrownBy(() -> decoder.decode(forged)).isInstanceOf(JwtException.class);
        mvc.perform(get("/auth/me").header("Authorization", "Bearer " + forged)).andExpect(status().isUnauthorized());
    }

    @Test
    void fr17BootstrapOnceAndLastAdminCannotDropOwnRole() throws Exception {
        bootstrap.bootstrap();   // chạy lại lần 2: không tạo thêm
        assertThat(jdbc.sql("SELECT COUNT(*) FROM user_roles WHERE role = 'ADMIN'").query(Integer.class).single())
                .isEqualTo(1);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM audit_events WHERE action = 'ADMIN_BOOTSTRAP'").query(Integer.class)
                .single()).isEqualTo(1);
        String adminToken = login("root@shop.local", "12345678");
        String adminId = decoder.decode(adminToken).getSubject();

        mvc.perform(put("/users/" + adminId + "/roles").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"CUSTOMER\"]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN"));

        String email = "nv-" + UUID.randomUUID() + "@shop.local";
        String userId = JsonPath.read(register(email, "matkhau123").andReturn().getResponse().getContentAsString(), "$.id");
        String customerToken = login(email, "matkhau123");
        mvc.perform(put("/users/" + userId + "/roles").header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"ADMIN\"]}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(put("/users/" + userId + "/roles").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"ADMIN\",\"CUSTOMER\"]}"))
                .andExpect(status().isOk());
        // Có 2 ADMIN: ADMIN đầu gỡ quyền người kia được, nhưng vẫn không tự gỡ quyền mình.
        mvc.perform(put("/users/" + userId + "/roles").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"CUSTOMER\"]}"))
                .andExpect(status().isOk());
        mvc.perform(put("/users/" + adminId + "/roles").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roles\":[\"CUSTOMER\"]}"))
                .andExpect(status().isConflict());
    }

    private org.springframework.test.web.servlet.ResultActions register(String email, String password) throws Exception {
        return mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"fullName\":\"Khach\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions loginRaw(String email, String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private String login(String email, String password) throws Exception {
        return JsonPath.read(loginRaw(email, password).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(), "$.accessToken");
    }
}
