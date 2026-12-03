package org.tunelad.account;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.server.context.WebSessionServerSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.session.DefaultWebSessionManager;
import org.springframework.web.server.session.WebSessionManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.tunelad.RedisContainerDefinition;
import org.tunelad.TestContainerDefinitions;
import org.tunelad.TestSecurityConfiguration;
import org.tunelad.TestTokens;
import org.tunelad.TuneladApplication;
import org.tunelad.media.internal.DisabledMediaProcessors;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for openspec/specs/account, "A login is shared by every application instance": two application contexts
 * share one PostgreSQL and one Valkey, as two replicas would. As in BrowserSessionSecurityIT, the provider's side
 * of a login is not run: the test stores a logged-in session, as a successful login leaves it, in the first
 * instance's session store, and sends its cookie to either instance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestContainerDefinitions.class, DisabledMediaProcessors.class})
@TestPropertySource(properties = {
        "tunelad.test.stub.ffmpeg=true",
        "tunelad.test.stub.ffprobe=true"
})
class SharedSessionIT {

    @LocalServerPort
    int port;

    @Autowired
    WebSessionManager sessionManager;

    @Autowired
    GrantedAuthoritiesMapper authoritiesMapper;

    @Autowired
    ReactiveStringRedisTemplate redis;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    @Qualifier("valkeyContainer")
    GenericContainer<?> valkey;

    @Autowired
    DatabaseClient db;

    ConfigurableApplicationContext secondInstance;
    WebTestClient first;
    WebTestClient second;

    @BeforeEach
    void startTwoInstances() {
        db.sql("DELETE FROM account_accounts").then().block();
        secondInstance = new SpringApplicationBuilder(
                TuneladApplication.class,
                TestSecurityConfiguration.class,
                DisabledMediaProcessors.class)
                .run(
                        "--server.port=0",
                        "--spring.main.banner-mode=off",
                        "--tunelad.test.stub.ffmpeg=true",
                        "--tunelad.test.stub.ffprobe=true",
                        "--spring.r2dbc.url=r2dbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432)
                                + "/" + postgres.getDatabaseName(),
                        "--spring.r2dbc.username=" + postgres.getUsername(),
                        "--spring.r2dbc.password=" + postgres.getPassword(),
                        "--spring.datasource.url=" + postgres.getJdbcUrl(),
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword(),
                        "--spring.data.redis.host=" + valkey.getHost(),
                        "--spring.data.redis.port=" + valkey.getMappedPort(RedisContainerDefinition.PORT));
        first = client(port);
        second = client(Integer.parseInt(secondInstance.getEnvironment().getProperty("local.server.port")));
    }

    @AfterEach
    void stopSecondInstance() {
        secondInstance.close();
    }

    @Test
    void a_login_made_through_one_instance_is_honoured_by_the_other() {
        var session = aliceSession();

        second.get().uri("/api/me").cookie("SESSION", session).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.displayName").isEqualTo("Alice Liddell");
        first.get().uri("/api/me").cookie("SESSION", session).exchange().expectStatus().isOk();
    }

    @Test
    void the_session_is_stored_as_json() {
        var session = aliceSession();

        var stored = redis.<String, String>opsForHash()
                .get("spring:session:sessions:" + session, "sessionAttr:SPRING_SECURITY_CONTEXT")
                .block(Duration.ofSeconds(10));

        assertThat(stored).startsWith("{").contains("sub-alice");
    }

    @Test
    void logging_out_through_one_instance_ends_the_session_on_the_other() {
        var session = aliceSession();
        var csrf = csrfToken(first);
        second.get().uri("/api/me").cookie("SESSION", session).exchange().expectStatus().isOk();

        first.post().uri("/logout")
                .cookie("SESSION", session).cookie("XSRF-TOKEN", csrf).header("X-XSRF-TOKEN", csrf)
                .exchange()
                .expectStatus().is3xxRedirection();

        second.get().uri("/api/me").cookie("SESSION", session).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void a_csrf_token_issued_by_one_instance_is_accepted_by_the_other() {
        var session = aliceSession();
        var csrf = csrfToken(first);

        // 404 and not 403: the track does not exist, but the request was let through
        second.put().uri("/api/tracks/unknown/favourite")
                .cookie("SESSION", session).cookie("XSRF-TOKEN", csrf).header("X-XSRF-TOKEN", csrf)
                .exchange()
                .expectStatus().isNotFound();
        second.post().uri("/api/playlists")
                .cookie("SESSION", session).cookie("XSRF-TOKEN", csrf).header("X-XSRF-TOKEN", csrf)
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{\"name\":\"Shared tunes\"}")
                .exchange()
                .expectStatus().isCreated();
        // and without the token it is still refused
        second.put().uri("/api/tracks/unknown/favourite").cookie("SESSION", session)
                .exchange()
                .expectStatus().isForbidden();
    }

    private static WebTestClient client(int port) {
        return WebTestClient.bindToServer().baseUrl("http://localhost:" + port).responseTimeout(Duration.ofSeconds(30)).build();
    }

    private String csrfToken(WebTestClient instance) {
        var cookie = instance.get().uri("/api/tracks").exchange()
                .returnResult(String.class).getResponseCookies().getFirst("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        return cookie.getValue();
    }

    /** Stores, in the first instance's session store, the session of alice after a login through Keycloak. */
    private String aliceSession() {
        var now = Instant.now();
        var idToken = OidcIdToken.withTokenValue("id-token")
                .issuer(TestTokens.ISSUER).subject("sub-alice")
                .claim("name", "Alice Liddell").claim("preferred_username", "alice")
                .issuedAt(now).expiresAt(now.plusSeconds(300))
                .build();
        var authorities = authoritiesMapper.mapAuthorities(List.of(new OidcUserAuthority(idToken)));
        var user = new DefaultOidcUser(authorities, idToken);
        var login = new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak");

        var store = ((DefaultWebSessionManager) sessionManager).getSessionStore();
        var session = store.createWebSession().block();
        session.getAttributes().put(WebSessionServerSecurityContextRepository.DEFAULT_SPRING_SECURITY_CONTEXT_ATTR_NAME,
                new SecurityContextImpl(login));
        session.start();
        session.save().block();
        return session.getId();
    }
}
