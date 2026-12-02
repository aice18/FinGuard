package com.fraudplatform.alerts.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.fraudplatform.alerts.application.AuditQueryService;
import com.fraudplatform.alerts.application.TamperEvidentAuditRecord;
import com.fraudplatform.alerts.infrastructure.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(SecurityConfig.class)
@WebMvcTest(AuditController.class)
class AuditControllerSecurityTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private AuditQueryService queries;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("Missing token gets 401 and ANALYST gets 403 on /api/v1/audit")
    void enforcesAdminOrSupervisorRole() {
        assertThat(mvc.get().uri("/api/v1/audit").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.get().uri("/api/v1/audit").with(user("analyst-1", "ANALYST")).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("ADMIN and SUPERVISOR can inspect tamper-evident audit records")
    void adminCanReadAuditLog() {
        given(queries.query(Optional.of("alrt-1"), 50)).willReturn(List.of(new TamperEvidentAuditRecord(
                1L, "supervisor-1", "ALERT_TRANSITION", "ALERT", "alrt-1",
                "hash123", "0000", "transition=UNDER_REVIEW->CONFIRMED_FRAUD", Instant.parse("2026-10-09T19:00:00Z"))));

        var result = mvc.get().uri("/api/v1/audit?alertId=alrt-1").with(user("admin-1", "ADMIN")).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$[0].payloadHash").isEqualTo("hash123");
    }

    private static RequestPostProcessor user(String name, String... roles) {
        return jwt().jwt(token -> token.subject(name)).authorities(
                java.util.Arrays.stream(roles)
                        .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                        .toList());
    }
}
