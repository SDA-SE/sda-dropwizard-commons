package org.sdase.commons.server.kafka;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.internals.BrokerSecurityConfigs;
import org.sdase.commons.server.kafka.config.ConsumerConfig;
import org.sdase.commons.server.kafka.config.ProducerConfig;

final class OAuthBearerAllowedUrlsConfigurer {

  private static final Object SYSTEM_PROPERTY_LOCK = new Object();

  private static String automaticallyConfiguredValue;

  private OAuthBearerAllowedUrlsConfigurer() {}

  static void configure(KafkaConfiguration configuration) {
    if (!configuration.isAutoConfigureOAuthBearerAllowedUrls()) {
      return;
    }

    Set<String> tokenEndpoints = tokenEndpoints(configuration);
    if (tokenEndpoints.isEmpty()) {
      return;
    }

    synchronized (SYSTEM_PROPERTY_LOCK) {
      String currentValue =
          System.getProperty(BrokerSecurityConfigs.ALLOWED_SASL_OAUTHBEARER_URLS_CONFIG);
      if (currentValue != null && !currentValue.equals(automaticallyConfiguredValue)) {
        return;
      }

      Set<String> allowedUrls = new LinkedHashSet<>();
      if (currentValue != null) {
        for (String allowedUrl : currentValue.split(",")) {
          if (StringUtils.isNotBlank(allowedUrl)) {
            allowedUrls.add(allowedUrl.trim());
          }
        }
      }
      allowedUrls.addAll(tokenEndpoints);

      automaticallyConfiguredValue = String.join(",", allowedUrls);
      System.setProperty(
          BrokerSecurityConfigs.ALLOWED_SASL_OAUTHBEARER_URLS_CONFIG, automaticallyConfiguredValue);
    }
  }

  private static Set<String> tokenEndpoints(KafkaConfiguration configuration) {
    Set<String> tokenEndpoints = new LinkedHashSet<>();
    addTokenEndpoint(configuration.getConfig(), tokenEndpoints);

    if (configuration.getAdminConfig() != null) {
      addTokenEndpoint(configuration.getAdminConfig().getConfig(), tokenEndpoints);
    }
    if (configuration.getConsumers() != null) {
      for (ConsumerConfig consumerConfig : configuration.getConsumers().values()) {
        if (consumerConfig != null) {
          addTokenEndpoint(consumerConfig.getConfig(), tokenEndpoints);
        }
      }
    }
    if (configuration.getProducers() != null) {
      for (ProducerConfig producerConfig : configuration.getProducers().values()) {
        if (producerConfig != null) {
          addTokenEndpoint(producerConfig.getConfig(), tokenEndpoints);
        }
      }
    }
    return tokenEndpoints;
  }

  private static void addTokenEndpoint(Map<String, String> config, Set<String> tokenEndpoints) {
    if (config == null) {
      return;
    }
    String tokenEndpoint = config.get(SaslConfigs.SASL_OAUTHBEARER_TOKEN_ENDPOINT_URL);
    if (StringUtils.isNotBlank(tokenEndpoint)) {
      tokenEndpoints.add(tokenEndpoint.trim());
    }
  }
}
