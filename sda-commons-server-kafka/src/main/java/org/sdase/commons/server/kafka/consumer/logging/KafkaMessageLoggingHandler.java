package org.sdase.commons.server.kafka.consumer.logging;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.sdase.commons.server.kafka.consumer.MessageHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/** Decorates a message handler with a processing log. */
public class KafkaMessageLoggingHandler<K, V> implements MessageHandler<K, V> {

  private static final Logger LOGGER = LoggerFactory.getLogger(KafkaMessageLoggingHandler.class);
  private static final String MISSING_MESSAGE_VALUE = "MissingMessageValue";

  private final String listenerName;
  private final MessageHandler<K, V> delegate;
  private final KafkaMessageLogMetadataExtractor<V> metadataExtractor;

  public KafkaMessageLoggingHandler(
      String listenerName,
      MessageHandler<K, V> delegate,
      KafkaMessageLogMetadataExtractor<V> metadataExtractor) {
    if (listenerName == null || listenerName.isBlank()) {
      throw new IllegalArgumentException("listenerName must not be blank");
    }
    this.listenerName = listenerName;
    this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
    this.metadataExtractor = Objects.requireNonNull(metadataExtractor, "metadataExtractor");
  }

  /**
   * Creates a logging handler for structured-mode CloudEvents.
   *
   * @param listenerName stable name of the consumer or listener
   * @param delegate the business message handler
   * @param objectMapper the application's object mapper
   * @return a handler that extracts CloudEvent attributes from the JSON representation
   */
  public static <K, V> KafkaMessageLoggingHandler<K, V> forCloudEvents(
      String listenerName, MessageHandler<K, V> delegate, ObjectMapper objectMapper) {
    return new KafkaMessageLoggingHandler<>(
        listenerName, delegate, CloudEventMetadataExtractor.fromJson(objectMapper));
  }

  @Override
  public void handle(ConsumerRecord<K, V> consumerRecord) {
    if (consumerRecord == null) {
      delegate.handle(null);
      return;
    }

    Map<String, String> fields = new LinkedHashMap<>();
    Map<String, String> previous = new LinkedHashMap<>();
    try {
      fields.put("topicName", consumerRecord.topic());
      fields.put("listenerName", listenerName);
      fields.put("kafkaMessageKey", Objects.toString(consumerRecord.key(), ""));
      fields.put("partition", Integer.toString(consumerRecord.partition()));
      fields.put("offset", Long.toString(consumerRecord.offset()));
      addMetadata(consumerRecord, fields);
      putContext(fields, previous);
    } catch (RuntimeException failure) {
      restoreContext(previous);
      LOGGER.warn(
          "Failed to prepare Kafka processing log at partition={}, offset={}: {}",
          consumerRecord.partition(),
          consumerRecord.offset(),
          failure.getClass().getName());
      delegate.handle(consumerRecord);
      return;
    }

    try {
      delegate.handle(consumerRecord);
    } catch (RuntimeException failure) {
      logProcessingAttempt(fields, failure.getClass().getName());
      throw failure;
    } finally {
      restoreContext(previous);
    }
    logProcessingAttempt(fields, consumerRecord.value() == null ? MISSING_MESSAGE_VALUE : null);
  }

  private void addMetadata(ConsumerRecord<K, V> consumerRecord, Map<String, String> fields) {
    if (consumerRecord.value() == null) {
      return;
    }
    try {
      Map<String, String> extra =
          Objects.requireNonNull(metadataExtractor.extract(consumerRecord.value()), "metadata")
              .asMap();
      for (String key : extra.keySet()) {
        if (fields.containsKey(key) || key.equals("successType") || key.equals("errorType")) {
          throw new IllegalArgumentException("Invalid Kafka metadata key");
        }
      }
      fields.putAll(extra);
    } catch (RuntimeException failure) {
      LOGGER.warn(
          "Failed to extract Kafka log metadata at partition={}, offset={}: {}",
          consumerRecord.partition(),
          consumerRecord.offset(),
          failure.getClass().getName());
    }
  }

  private void logProcessingAttempt(Map<String, String> fields, String errorType) {
    Map<String, String> previous = new LinkedHashMap<>();
    try {
      if (!LOGGER.isInfoEnabled()) {
        return;
      }
      Map<String, String> outcome =
          Map.of(
              "successType",
              errorType == null ? "OK" : "ERROR",
              "errorType",
              Objects.toString(errorType, ""));
      fields.putAll(outcome);
      putContext(fields, previous);
      LOGGER.info("Kafka message processed: {}", KafkaMessageLogMetadata.of(fields));
    } catch (RuntimeException failure) {
      LOGGER.warn(
          "Failed to write Kafka processing log at partition={}, offset={}: {}",
          fields.get("partition"),
          fields.get("offset"),
          failure.getClass().getName());
    } finally {
      restoreContext(previous);
    }
  }

  private static void putContext(Map<String, String> fields, Map<String, String> previous) {
    fields.forEach(
        (key, value) -> {
          previous.put(key, MDC.get(key));
          MDC.put(key, value);
        });
  }

  private static void restoreContext(Map<String, String> previous) {
    previous.forEach(
        (key, value) -> {
          if (value == null) {
            MDC.remove(key);
          } else {
            MDC.put(key, value);
          }
        });
  }
}
