package org.tunelad.infrastructure.web.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.security.jackson.SecurityJacksonModules;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

/**
 * Web sessions live in Redis/Valkey (Spring Session, configured by Spring Boot), so that a login made through one
 * instance of the application is honoured by every other. They are stored as JSON, never as serialized Java objects.
 * <p>
 * Spring Security's Jackson modules say which of its types a session may hold (the security context with its OAuth2
 * token and OIDC user, the pending authorization request) and write their type names only for those: there is no
 * default typing that would let any class be read back. What the allowlist does not know fails to read.
 */
@Configuration(proxyBeanMethods = false)
class SessionConfig {

    /** The name Spring Session looks for to serialize the attributes of a session. */
    @Bean
    RedisSerializer<Object> springSessionDefaultRedisSerializer() {
        return sessionSerializer(SessionConfig.class.getClassLoader());
    }

    static RedisSerializer<Object> sessionSerializer(ClassLoader classLoader) {
        // Claims of the ID token hold what Spring Security's own list leaves out: the issuer as a java.net.URL once
        // the token is decoded, and possibly immutable JDK collections (List.of)
        var allowlist = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("java.util.ImmutableCollections$")
                .allowIfSubType(java.net.URL.class);
        var mapper = JsonMapper.builder()
                .addModules(SecurityJacksonModules.getModules(classLoader, allowlist))
                .build();
        return new GenericJacksonJsonRedisSerializer(mapper);
    }
}
