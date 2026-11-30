package org.sdase.commons.server.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sdase.commons.server.kafka.config.ConsumerConfig;
import org.sdase.commons.server.kafka.config.ProducerConfig;

class OAuthBearerAllowedUrlsConfigurerTest {

  private static final String TOKEN_ENDPOINT_CONFIG = "sasl.oauthbearer.token.endpoint.url";
  private static final String ALLOWED_URLS_SYSTEM_PROPERTY =
      "org.apache.kafka.sasl.oauthbearer.allowed.urls";

  private String originalAllowedUrls;

  @BeforeEach
  void saveAndClearSystemProperty() {
    originalAllowedUrls = System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY);
    System.clearProperty(ALLOWED_URLS_SYSTEM_PROPERTY);
  }

  @AfterEach
  void restoreSystemProperty() {
    if (originalAllowedUrls == null) {
      System.clearProperty(ALLOWED_URLS_SYSTEM_PROPERTY);
    } else {
      System.setProperty(ALLOWED_URLS_SYSTEM_PROPERTY, originalAllowedUrls);
    }
  }

  @Test
  void shouldAllowConfiguredTokenEndpointWhenSystemPropertyIsAbsent() {
    KafkaConfiguration configuration = new KafkaConfiguration();
    configuration.setAutoConfigureOAuthBearerAllowedUrls(true);
    configuration.setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, "https://idp.example.com/token"));

    OAuthBearerAllowedUrlsConfigurer.configure(configuration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY))
        .isEqualTo("https://idp.example.com/token");
  }

  @Test
  void shouldPreserveExplicitSystemProperty() {
    System.setProperty(ALLOWED_URLS_SYSTEM_PROPERTY, "https://trusted.example.com/token");
    KafkaConfiguration configuration = new KafkaConfiguration();
    configuration.setAutoConfigureOAuthBearerAllowedUrls(true);
    configuration.setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, "https://idp.example.com/token"));

    OAuthBearerAllowedUrlsConfigurer.configure(configuration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY))
        .isEqualTo("https://trusted.example.com/token");
  }

  @Test
  void shouldAllowEndpointsFromAllKafkaClientConfigurations() {
    KafkaConfiguration configuration = new KafkaConfiguration();
    configuration.setAutoConfigureOAuthBearerAllowedUrls(true);
    configuration.setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, " https://base.example.com/token "));
    configuration
        .getAdminConfig()
        .setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, "https://admin.example.com/token"));
    configuration.setConsumers(
        Map.of(
            "consumer",
            ConsumerConfig.builder()
                .addConfig(TOKEN_ENDPOINT_CONFIG, "https://consumer.example.com/token")
                .build()));
    configuration.setProducers(
        Map.of(
            "producer",
            ProducerConfig.builder()
                .addConfig(TOKEN_ENDPOINT_CONFIG, "https://producer.example.com/token")
                .build()));

    OAuthBearerAllowedUrlsConfigurer.configure(configuration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY).split(","))
        .containsExactly(
            "https://base.example.com/token",
            "https://admin.example.com/token",
            "https://consumer.example.com/token",
            "https://producer.example.com/token");
  }

  @Test
  void shouldCombineAutomaticallyConfiguredEndpointsFromMultipleBundles() {
    KafkaConfiguration firstConfiguration = new KafkaConfiguration();
    firstConfiguration.setAutoConfigureOAuthBearerAllowedUrls(true);
    firstConfiguration.setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, "https://first.example.com/token"));
    KafkaConfiguration secondConfiguration = new KafkaConfiguration();
    secondConfiguration.setAutoConfigureOAuthBearerAllowedUrls(true);
    secondConfiguration.setConfig(
        Map.of(TOKEN_ENDPOINT_CONFIG, "https://second.example.com/token"));

    OAuthBearerAllowedUrlsConfigurer.configure(firstConfiguration);
    OAuthBearerAllowedUrlsConfigurer.configure(secondConfiguration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY).split(","))
        .containsExactly("https://first.example.com/token", "https://second.example.com/token");
  }

  @Test
  void shouldNotSetSystemPropertyWithoutConfiguredTokenEndpoint() {
    KafkaConfiguration configuration = new KafkaConfiguration();
    configuration.setAutoConfigureOAuthBearerAllowedUrls(true);

    OAuthBearerAllowedUrlsConfigurer.configure(configuration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY)).isNull();
  }

  @Test
  void shouldNotSetSystemPropertyWhenAutoConfigurationIsDisabled() {
    KafkaConfiguration configuration = new KafkaConfiguration();
    configuration.setConfig(Map.of(TOKEN_ENDPOINT_CONFIG, "https://idp.example.com/token"));
    configuration.setAutoConfigureOAuthBearerAllowedUrls(false);

    OAuthBearerAllowedUrlsConfigurer.configure(configuration);

    assertThat(System.getProperty(ALLOWED_URLS_SYSTEM_PROPERTY)).isNull();
  }
}
