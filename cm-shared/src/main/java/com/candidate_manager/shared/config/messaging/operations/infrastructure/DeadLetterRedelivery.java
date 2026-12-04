package com.candidate_manager.shared.config.messaging.operations.infrastructure;

import com.candidate_manager.shared.config.messaging.operations.application.BrokerUnavailableException;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.GetResponse;
import com.rabbitmq.client.ReturnListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
public class DeadLetterRedelivery {

    private static final String DEFAULT_EXCHANGE = "";
    private static final boolean MANDATORY = true;
    private static final boolean SINGLE_MESSAGE = false;
    private static final boolean MANUAL_ACKNOWLEDGEMENT = false;
    private static final boolean REQUEUE = true;

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    public DeadLetterRedelivery(RabbitTemplate rabbitTemplate,
                                @Value("${messaging.redelivery.confirm-timeout}") Duration confirmTimeout) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    public RedeliveryBatch moveMessages(String sourceQueue, String targetQueue, int limit) {
        try {
            return rabbitTemplate.invoke(operations ->
                    operations.execute(channel -> moveMessages(channel, sourceQueue, targetQueue, limit)));
        } catch (AmqpException brokerFailure) {
            throw new BrokerUnavailableException(brokerFailure);
        }
    }

    private RedeliveryBatch moveMessages(Channel channel, String sourceQueue, String targetQueue, int limit) throws Exception {
        AtomicBoolean returnedAsUnroutable = new AtomicBoolean();
        ReturnListener unroutableMessageListener = channel.addReturnListener(returned -> returnedAsUnroutable.set(true));
        try {
            int moved = 0;
            while (moved < limit) {
                GetResponse deadLetter = channel.basicGet(sourceQueue, MANUAL_ACKNOWLEDGEMENT);
                if (deadLetter == null) {
                    return new RedeliveryBatch(moved, false);
                }
                long deliveryTag = deadLetter.getEnvelope().getDeliveryTag();
                returnedAsUnroutable.set(false);
                if (!publishAndConfirm(channel, deadLetter, targetQueue, returnedAsUnroutable)) {
                    log.error("Redelivery from {} to {} was not accepted by the broker, stopping the batch after {} messages",
                            sourceQueue, targetQueue, moved);
                    returnToDeadLetterQueue(channel, deliveryTag);
                    return new RedeliveryBatch(moved, true);
                }
                channel.basicAck(deliveryTag, SINGLE_MESSAGE);
                moved++;
            }
            return new RedeliveryBatch(moved, false);
        } finally {
            channel.removeReturnListener(unroutableMessageListener);
        }
    }

    private boolean publishAndConfirm(Channel channel, GetResponse deadLetter, String targetQueue,
                                      AtomicBoolean returnedAsUnroutable) {
        try {
            channel.basicPublish(DEFAULT_EXCHANGE, targetQueue, MANDATORY, deadLetter.getProps(), deadLetter.getBody());
            channel.waitForConfirmsOrDie(confirmTimeout.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception publishFailure) {
            log.error("Redelivered message to {} was not confirmed", targetQueue, publishFailure);
            return false;
        }
        return !returnedAsUnroutable.get();
    }

    private static void returnToDeadLetterQueue(Channel channel, long deliveryTag) {
        if (!channel.isOpen()) {
            return;
        }
        try {
            channel.basicNack(deliveryTag, SINGLE_MESSAGE, REQUEUE);
        } catch (Exception nackFailure) {
            log.warn("Could not return message {} to its dead-letter queue; the broker requeues it when the channel closes",
                    deliveryTag, nackFailure);
        }
    }

    public record RedeliveryBatch(int movedMessageCount, boolean stoppedByBrokerFailure) {
    }
}
