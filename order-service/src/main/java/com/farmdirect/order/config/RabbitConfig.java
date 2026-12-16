package com.farmdirect.order.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    @Bean
    MessageConverter eventMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    DirectExchange ordersExchange() {
        return new DirectExchange("farmdirect.orders", true, false);
    }

    @Bean
    Queue consumerOrderQueue() {
        return QueueBuilder.durable("consumer.order-events")
                .withArgument("x-dead-letter-exchange", "farmdirect.orders.dlx")
                .withArgument("x-dead-letter-routing-key", "order.dead").build();
    }

    @Bean
    DirectExchange orderDeadLetterExchange() {
        return new DirectExchange("farmdirect.orders.dlx", true, false);
    }

    @Bean
    Queue consumerOrderDeadLetterQueue() {
        return QueueBuilder.durable("consumer.order-events.dlq").build();
    }

    @Bean
    Binding orderBinding(Queue consumerOrderQueue, DirectExchange ordersExchange) {
        return BindingBuilder.bind(consumerOrderQueue).to(ordersExchange).with("order.placed");
    }

    @Bean
    Binding cancelledOrderBinding(Queue consumerOrderQueue, DirectExchange ordersExchange) {
        return BindingBuilder.bind(consumerOrderQueue).to(ordersExchange).with("order.cancelled");
    }

    @Bean
    Binding deliveredOrderBinding(Queue consumerOrderQueue, DirectExchange ordersExchange) {
        return BindingBuilder.bind(consumerOrderQueue).to(ordersExchange).with("order.delivered");
    }

    @Bean
    Binding ratedFarmerBinding(Queue consumerOrderQueue, DirectExchange ordersExchange) {
        return BindingBuilder.bind(consumerOrderQueue).to(ordersExchange).with("farmer.rated");
    }

    @Bean
    Binding deadLetterBinding(Queue consumerOrderDeadLetterQueue, DirectExchange orderDeadLetterExchange) {
        return BindingBuilder.bind(consumerOrderDeadLetterQueue).to(orderDeadLetterExchange).with("order.dead");
    }
}
