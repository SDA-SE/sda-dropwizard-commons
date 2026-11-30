package org.sdase.commons.server.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.junit.jupiter.api.Test;

class KafkaConfigurationTest {

  @Test
  void shouldAutoConfigureOAuthBearerAllowedUrlsByDefault() {
    assertThat(new KafkaConfiguration().isAutoConfigureOAuthBearerAllowedUrls()).isTrue();
  }

  @Test
  void shouldDisableOAuthBearerAllowedUrlsAutoConfigurationFromYaml()
      throws JsonProcessingException {
    KafkaConfiguration configuration =
        new YAMLMapper()
            .readValue("autoConfigureOAuthBearerAllowedUrls: false", KafkaConfiguration.class);

    assertThat(configuration.isAutoConfigureOAuthBearerAllowedUrls()).isFalse();
  }
}
