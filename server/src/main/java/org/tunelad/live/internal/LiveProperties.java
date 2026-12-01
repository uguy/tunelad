package org.tunelad.live.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * How live UI updates travel: through Redis pub/sub between application instances (the connection is the standard
 * {@code spring.data.redis.*}), then to browsers over Server-Sent Events.
 *
 * @param heartbeat how often an idle event stream receives a comment line, so proxies do not close it
 */
@ConfigurationProperties("tunelad.live")
public record LiveProperties(@DefaultValue("15s") Duration heartbeat) {
}
