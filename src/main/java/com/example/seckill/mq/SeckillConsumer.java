package com.example.seckill.mq;

import com.example.seckill.dto.SeckillMessage;
import com.example.seckill.entity.Order;
import com.example.seckill.mapper.GoodsMapper;
import com.example.seckill.mapper.OrderMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class SeckillConsumer {

    private final GoodsMapper goodsMapper;
    private final OrderMapper orderMapper;
    private final RedisTemplate<String, Object> redisTemplate;

    public static final String RESULT_KEY_PREFIX = "seckill:result:";

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NAME)
    public void handleSeckill(SeckillMessage message, Channel channel,
                              @Header(AmqpHeaders.DELIVERY_TAG) long tag) {
        Long userId = message.getUserId();
        Long goodsId = message.getGoodsId();
        String resultKey = RESULT_KEY_PREFIX + userId + ":" + goodsId;

        try {
            // 1. 检查是否已秒杀过（防重复）
            Order existing = orderMapper.selectByUserIdAndGoodsId(userId, goodsId);
            if (existing != null) {
                log.warn("用户重复秒杀 userId={} goodsId={}", userId, goodsId);
                redisTemplate.opsForValue().set(resultKey, "DUPLICATE");
                channel.basicAck(tag, false);
                return;
            }

            // 2. MySQL 行锁扣库存（stock > 0 防超卖）
            int affected = goodsMapper.deductStock(goodsId);
            if (affected == 0) {
                log.warn("MySQL库存不足 userId={} goodsId={}", userId, goodsId);
                redisTemplate.opsForValue().set(resultKey, "SOLD_OUT");
                channel.basicAck(tag, false);
                return;
            }

            // 3. 创建订单
            Order order = new Order();
            order.setUserId(userId);
            order.setGoodsId(goodsId);
            order.setStatus(1);  // 秒杀成功
            order.setCreateTime(LocalDateTime.now());
            orderMapper.insert(order);

            // 4. 秒杀结果写入 Redis
            redisTemplate.opsForValue().set(resultKey, "SUCCESS:" + order.getId());
            log.info("秒杀成功 userId={} goodsId={} orderId={}", userId, goodsId, order.getId());

            // 5. 手动 ACK
            channel.basicAck(tag, false);

        } catch (Exception e) {
            log.error("消费秒杀消息异常 userId={} goodsId={}", userId, goodsId, e);
            try {
                // 可重试异常，不 ACK 让消息重回队尾；或根据业务选择 NACK+requeue
                channel.basicNack(tag, false, true);
            } catch (IOException ex) {
                log.error("NACK失败", ex);
            }
        }
    }
}
