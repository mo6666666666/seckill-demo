package com.example.seckill.mq;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeadLetterConsumer {

    private final JdbcTemplate jdbcTemplate;

    @RabbitListener(queues = RabbitMQConfig.DLX_QUEUE)
    public void handleDeadLetter(Message message) {
        String body = new String(message.getBody());
        String consumerQueue = message.getMessageProperties().getConsumerQueue();
        log.error("[死信告警] 消息消费失败进入死信队列 " +
                "consumerQueue={} body={}", consumerQueue, body);

        // 写入告警表
        jdbcTemplate.update(
                "INSERT INTO seckill_alert (queue_name, message_body, create_time) VALUES (?, ?, ?)",
                consumerQueue, body, LocalDateTime.now()
        );
    }
}
