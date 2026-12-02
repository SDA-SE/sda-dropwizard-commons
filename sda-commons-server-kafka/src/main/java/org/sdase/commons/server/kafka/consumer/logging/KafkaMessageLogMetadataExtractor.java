package org.sdase.commons.server.kafka.consumer.logging;

/** Extracts the fields of a Kafka message value that identify it in logs. */
@FunctionalInterface
public interface KafkaMessageLogMetadataExtractor<V> {

  KafkaMessageLogMetadata extract(V value);
}
