package com.candidate_manager.shared.config.messaging.operations.infrastructure;

import com.candidate_manager.shared.config.messaging.operations.application.BrokerUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.stereotype.Component;

import java.util.OptionalLong;

@Component
@RequiredArgsConstructor
public class BrokerQueueInspector {

    private final RabbitAdmin rabbitAdmin;

    public OptionalLong messageCount(String queue) {
        QueueInformation information;
        try {
            information = rabbitAdmin.getQueueInfo(queue);
        } catch (AmqpException brokerFailure) {
            throw new BrokerUnavailableException(brokerFailure);
        }
        return information == null ? OptionalLong.empty() : OptionalLong.of(information.getMessageCount());
    }
}
