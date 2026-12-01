package org.tunelad.infrastructure.observability;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.SpanKind;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.web.server.context.WebSessionServerSecurityContextRepository;
import org.springframework.web.server.session.DefaultWebSessionManager;
import org.springframework.web.server.session.WebSessionManager;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Storing and reading a login in Valkey leaves client spans that name it, and none of them holds the session's id. */
@Import(CollectedSpans.class)
class SessionSpansTest extends AbstractApiTest {

    @Autowired CollectedSpans collected;
    @Autowired WebSessionManager sessionManager;
    @Autowired GrantedAuthoritiesMapper authoritiesMapper;

    @Test
    void a_login_and_the_request_that_follows_are_redis_client_spans_without_the_session_id() {
        var now = Instant.now();
        var idToken = OidcIdToken.withTokenValue("id-token").issuer(TestTokens.ISSUER).subject("sub-alice")
                .claim("name", "Alice Liddell").claim("preferred_username", "alice")
                .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var user = new DefaultOidcUser(authoritiesMapper.mapAuthorities(List.of(new OidcUserAuthority(idToken))), idToken);
        var session = ((DefaultWebSessionManager) sessionManager).getSessionStore().createWebSession().block();
        session.getAttributes().put(WebSessionServerSecurityContextRepository.DEFAULT_SPRING_SECURITY_CONTEXT_ATTR_NAME,
                new SecurityContextImpl(new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak")));
        session.start();
        session.save().block();

        client.get().uri("/api/me").cookie("SESSION", session.getId()).exchange().expectStatus().isOk();

        await().untilAsserted(() -> assertThat(collected.spans()).anySatisfy(span -> {
            assertThat(span.getKind()).isEqualTo(SpanKind.CLIENT);
            assertThat(span.getAttributes().get(AttributeKey.stringKey("db.system"))).isEqualTo("redis");
            assertThat(span.getAttributes().get(AttributeKey.stringKey("peer.service"))).isEqualTo("valkey");
        }));
        assertThat(collected.spans().stream()
                .filter(span -> "redis".equals(span.getAttributes().get(AttributeKey.stringKey("db.system")))))
                .isNotEmpty()
                .allSatisfy(span -> assertThat(span.getAttributes().toString() + span.getName())
                        .doesNotContain(session.getId()));
    }
}
