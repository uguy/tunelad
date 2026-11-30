package org.tunelad.identification.internal;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClient;
import org.springframework.context.annotation.Configuration;

@Configuration
@LoadBalancerClient(name = IdentificationInstances.SERVICE_ID, configuration = IdentificationInstances.class)
@EnableConfigurationProperties(IdentificationProperties.class)
class IdentificationConfig {
}
