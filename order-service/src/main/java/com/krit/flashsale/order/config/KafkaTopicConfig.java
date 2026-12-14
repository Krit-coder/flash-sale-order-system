package com.krit.flashsale.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    // Each service declares the topic it PRODUCES to
    @Bean
    public NewTopic orderEventsTopic() {
        return TopicBuilder.name(KafkaTopics.ORDER_EVENTS)
                .partitions(3)
                .replicas(1)        // single local broker; 3 in production
                .build();
    }

    // dead letters for inventory-events that THIS service could not process
    @Bean
    public NewTopic inventoryEventsDltTopic() {
        return TopicBuilder.name(KafkaTopics.INVENTORY_EVENTS_DLT).partitions(3).replicas(1).build();
    }

    // the topic we CONSUME: declare it too, so startup order between services doesn't matter
    @Bean
    public NewTopic inventoryEventsTopic() {
        return TopicBuilder.name(KafkaTopics.INVENTORY_EVENTS).partitions(3).replicas(1).build();
    }
}