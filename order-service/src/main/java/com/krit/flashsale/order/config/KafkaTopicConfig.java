package com.krit.flashsale.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(12).replicas(1).build();
    }

    @Bean NewTopic orderEventsTopic()        { return topic(KafkaTopics.ORDER_EVENTS); }        // produced
    @Bean NewTopic inventoryEventsTopic()    { return topic(KafkaTopics.INVENTORY_EVENTS); }    // consumed
    @Bean NewTopic paymentEventsTopic()      { return topic(KafkaTopics.PAYMENT_EVENTS); }      // consumed
    @Bean NewTopic inventoryEventsDltTopic() { return topic(KafkaTopics.INVENTORY_EVENTS_DLT); }
    @Bean NewTopic paymentEventsDltTopic()   { return topic(KafkaTopics.PAYMENT_EVENTS_DLT); }
}