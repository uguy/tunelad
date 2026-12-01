package org.tunelad.infrastructure.web.security;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.jackson.SecurityJacksonModules;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.server.csrf.DefaultCsrfToken;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spike for openspec change shared-state-in-redis: what a web session holds after an OpenID Connect login (the security
 * context with its token and user, the pending authorization request, the saved request, the CSRF token) survives a
 * round trip as JSON with Jackson 3 and Spring Security's allowlist modules, with no JDK serialization and no
 * permissive default typing.
 */
class SessionJsonSpikeTest {

    private final RedisSerializer<Object> serializer = serializer();

    static RedisSerializer<Object> serializer() {
        var allowlist = BasicPolymorphicTypeValidator.builder();
        var mapper = JsonMapper.builder()
                .addModules(SecurityJacksonModules.getModules(SessionJsonSpikeTest.class.getClassLoader(), allowlist))
                .build();
        return new GenericJacksonJsonRedisSerializer(mapper);
    }

    @Test
    void the_security_context_of_an_oidc_login_round_trips() {
        var now = Instant.now();
        var idToken = OidcIdToken.withTokenValue("id-token").issuer("https://idp").subject("sub-alice")
                .claim("name", "Alice Liddell").issuedAt(now).expiresAt(now.plusSeconds(300)).build();
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_USER"), new OidcUserAuthority(idToken));
        var user = new DefaultOidcUser(authorities, idToken);
        var context = new SecurityContextImpl(new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak"));

        var bytes = serializer.serialize(context);
        assertThat(new String(bytes, StandardCharsets.UTF_8)).startsWith("{").doesNotContain("¬í");
        var back = (SecurityContextImpl) serializer.deserialize(bytes);

        var login = (OAuth2AuthenticationToken) back.getAuthentication();
        assertThat(login.getAuthorizedClientRegistrationId()).isEqualTo("keycloak");
        var principal = (DefaultOidcUser) login.getPrincipal();
        assertThat(principal.getSubject()).isEqualTo("sub-alice");
        assertThat(principal.getIdToken().getTokenValue()).isEqualTo("id-token");
        assertThat(principal.getClaims()).containsEntry("name", "Alice Liddell");
        assertThat(login.getAuthorities()).extracting(Object::toString).contains("ROLE_USER");
    }

    @Test
    void the_pending_authorization_request_round_trips() {
        var request = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://idp/auth").clientId("tunelad").redirectUri("http://localhost/login/oauth2/code/keycloak")
                .scopes(java.util.Set.of("openid")).state("state-1").attributes(a -> a.put("registration_id", "keycloak")).build();
        // WebSessionOAuth2ServerAuthorizationRequestRepository keeps them in a map by state
        var pending = new HashMap<String, OAuth2AuthorizationRequest>(Map.of("state-1", request));

        @SuppressWarnings("unchecked")
        var back = (Map<String, OAuth2AuthorizationRequest>) serializer.deserialize(serializer.serialize(pending));

        assertThat(back.get("state-1").getState()).isEqualTo("state-1");
        assertThat(back.get("state-1").<String>getAttribute("registration_id")).isEqualTo("keycloak");
    }

    @Test
    void the_saved_request_and_the_csrf_token_round_trip() {
        // WebSessionServerRequestCache keeps the path and query of the request as a String
        assertThat(serializer.deserialize(serializer.serialize("/account?tab=1"))).isEqualTo("/account?tab=1");
        var csrf = new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "token-value");
        var back = (DefaultCsrfToken) serializer.deserialize(serializer.serialize(csrf));
        assertThat(back.getToken()).isEqualTo("token-value");
    }
}
