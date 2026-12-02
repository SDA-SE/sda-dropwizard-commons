package org.sdase.commons.server.kafka.consumer.logging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KafkaMessageLogMetadataTest {

  @Test
  void shouldRejectBlankFieldName() {
    // when / then
    assertThatThrownBy(() -> KafkaMessageLogMetadata.of(Map.of(" ", "value")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Metadata field names must not be blank");
  }

  @Test
  void shouldRejectNullFieldValue() {
    // given
    Map<String, String> fields = new HashMap<>();
    fields.put("commandId", null);

    // when / then
    assertThatThrownBy(() -> KafkaMessageLogMetadata.of(fields))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Metadata field values must not be null");
  }
}
