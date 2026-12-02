package org.sdase.commons.server.kafka.consumer.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudEventMetadataExtractorTest {

  @Test
  void shouldExtractAttributesFromStructuredCloudEvent() {
    // given
    var extractor = CloudEventMetadataExtractor.fromJson(new ObjectMapper());
    var event =
        new TestEvent(
            "event-1",
            URI.create("/source"),
            "example.created",
            "dataset-1",
            Map.of("secret", "value"));

    // when
    var metadata = extractor.extract(event);

    // then
    assertThat(metadata)
        .isEqualTo(
            KafkaMessageLogMetadata.of(
                Map.of(
                    "cloudEventId",
                    "event-1",
                    "cloudEventSource",
                    "/source",
                    "cloudEventType",
                    "example.created",
                    "cloudEventSubject",
                    "dataset-1")));
  }

  @Test
  void shouldLeaveMissingAttributesEmpty() {
    // given
    var extractor = CloudEventMetadataExtractor.fromJson(new ObjectMapper());

    // when
    var metadata = extractor.extract(Map.of("data", "value"));

    // then
    assertThat(metadata)
        .isEqualTo(
            KafkaMessageLogMetadata.of(
                Map.of("cloudEventId", "", "cloudEventSource", "", "cloudEventType", "")));
  }

  private record TestEvent(
      String id, URI source, String type, String subject, Map<String, String> data) {}
}
