package com.krit.flashsale.payment.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean   // produced
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(KafkaTopics.PAYMENT_EVENTS).partitions(12).replicas(1).build();
    }

    @Bean   // consumed: declared too, so startup order doesn't matter
    public NewTopic inventoryEventsTopic() {
        return TopicBuilder.name(KafkaTopics.INVENTORY_EVENTS).partitions(12).replicas(1).build();
    }

    @Bean   // this service's dead letters for inventory-events
    public NewTopic inventoryEventsDltTopic() {
        return TopicBuilder.name(KafkaTopics.INVENTORY_EVENTS_DLT).partitions(12).replicas(1).build();
    }
}