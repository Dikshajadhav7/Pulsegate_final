package io.pulsegate.analytics.config;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.pulsegate.analytics.kafka.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.kafka.KafkaConnectionDetails;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

@Configuration
public class KafkaProducerConfig {

    /** Same conventions as the probe engine: ISO-8601 timestamps, no type headers. */
    @Bean
    ProducerFactory<String, Object> producerFactory(
            KafkaProperties kafkaProperties, KafkaConnectionDetails connectionDetails, ObjectMapper objectMapper) {
        Map<String, Object> config = kafkaProperties.buildProducerProperties();
        // Connection details, not properties, carry the address when it comes
        // from somewhere other than spring.kafka.*, such as Testcontainers.
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, connectionDetails.getProducerBootstrapServers());
        JsonSerializer<Object> valueSerializer = new JsonSerializer<>(objectMapper);
        valueSerializer.setAddTypeInfo(false);
        return new DefaultKafkaProducerFactory<>(config, new StringSerializer(), valueSerializer);
    }

    @Bean
    KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    NewTopic burnRateTopic(
            @Value("${pulsegate.kafka.partitions:6}") int partitions,
            @Value("${pulsegate.kafka.replication-factor:1}") short replicationFactor) {
        return TopicBuilder.name(Topics.SLA_BURN_RATE).partitions(partitions).replicas(replicationFactor).build();
    }
}
