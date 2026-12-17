package com.krit.flashsale.inventory.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(12).replicas(1).build();
    }

    @Bean NewTopic inventoryEventsTopic()  { return topic(KafkaTopics.INVENTORY_EVENTS); }   // produced
    @Bean NewTopic orderEventsTopic()      { return topic(KafkaTopics.ORDER_EVENTS); }       // consumed
    @Bean NewTopic paymentEventsTopic()    { return topic(KafkaTopics.PAYMENT_EVENTS); }     // consumed
    @Bean NewTopic orderEventsDltTopic()   { return topic(KafkaTopics.ORDER_EVENTS_DLT); }
    @Bean NewTopic paymentEventsDltTopic() { return topic(KafkaTopics.PAYMENT_EVENTS_DLT); }
}