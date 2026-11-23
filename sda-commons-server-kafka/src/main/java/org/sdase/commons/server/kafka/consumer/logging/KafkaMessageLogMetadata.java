package org.sdase.commons.server.kafka.consumer.logging;

import static java.util.stream.Collectors.joining;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Named fields of a Kafka message that are added to the MDC and the processing log. */
public final class KafkaMessageLogMetadata {

  private static final KafkaMessageLogMetadata EMPTY = new KafkaMessageLogMetadata(Map.of());

  private final Map<String, String> fields;

  private KafkaMessageLogMetadata(Map<String, String> fields) {
    this.fields = fields;
  }

  public static KafkaMessageLogMetadata empty() {
    return EMPTY;
  }

  /**
   * Creates metadata with the given fields in their iteration order.
   *
   * @param fields field names and values that are safe to log
   * @return the metadata
   * @throws IllegalArgumentException if a field name is blank or a value is null
   */
  public static KafkaMessageLogMetadata of(Map<String, String> fields) {
    Objects.requireNonNull(fields, "fields must not be null");
    Map<String, String> copy = new LinkedHashMap<>();
    fields.forEach(
        (key, value) -> {
          if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Metadata field names must not be blank");
          }
          if (value == null) {
            throw new IllegalArgumentException("Metadata field values must not be null");
          }
          copy.put(key, value);
        });
    return new KafkaMessageLogMetadata(Collections.unmodifiableMap(copy));
  }

  public Map<String, String> asMap() {
    return fields;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof KafkaMessageLogMetadata metadata && fields.equals(metadata.fields);
  }

  @Override
  public int hashCode() {
    return fields.hashCode();
  }

  @Override
  public String toString() {
    return fields.entrySet().stream()
        .map(field -> field.getKey() + "=" + field.getValue())
        .collect(joining(", "));
  }
}
