package com.shopflow.inventory.infrastructure.messaging;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.shopflow.common.messaging.KafkaMessagingConfiguration;

/** Outbox publisher, processed_messages, retry và DLT dùng chung (shop-common, T07). */
@Configuration(proxyBeanMethods = false)
@Import(KafkaMessagingConfiguration.class)
public class MessagingConfiguration {
}
