package org.sdase.commons.server.kafka.consumer.logging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Extracts the identifying CloudEvent attributes from a Kafka message value. */
final class CloudEventMetadataExtractor {

  private CloudEventMetadataExtractor() {}

  /**
   * Reads the CloudEvent attributes from the JSON representation of a structured-mode CloudEvent.
   *
   * @param objectMapper the application's object mapper used to serialize the value
   * @return an extractor for the given mapper
   */
  static <V> KafkaMessageLogMetadataExtractor<V> fromJson(ObjectMapper objectMapper) {
    Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    return value -> {
      JsonNode cloudEvent = objectMapper.valueToTree(value);
      Map<String, String> fields = new LinkedHashMap<>();
      fields.put("cloudEventId", cloudEvent.path("id").asText(""));
      fields.put("cloudEventSource", cloudEvent.path("source").asText(""));
      fields.put("cloudEventType", cloudEvent.path("type").asText(""));
      if (cloudEvent.hasNonNull("subject")) {
        fields.put("cloudEventSubject", cloudEvent.get("subject").asText());
      }
      return KafkaMessageLogMetadata.of(fields);
    };
  }
}
