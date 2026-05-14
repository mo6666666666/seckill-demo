package com.example.seckill.mq;

import com.example.seckill.dto.SeckillMessage;
import com.example.seckill.entity.Order;
import com.example.seckill.mapper.GoodsMapper;
import com.example.seckill.mapper.OrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class SeckillConsumer {

    private final GoodsMapper goodsMapper;
    private final OrderMapper orderMapper;
    private final RedisTemplate<String, Object> redisTemplate;

    public static final String RESULT_KEY_PREFIX = "seckill:result:";
    private static final String LOCK_KEY_PREFIX = "lock:order:";
    private static final Duration LOCK_EXPIRE = Duration.ofSeconds(10);

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NAME)
    public void handleSeckill(SeckillMessage message) {
        Long userId = message.getUserId();
        Long goodsId = message.getGoodsId();
        String resultKey = RESULT_KEY_PREFIX + userId + ":" + goodsId;
        String lockKey = LOCK_KEY_PREFIX + userId + ":" + goodsId;

        // 1. Redis 分布式锁防重复下单
        Boolean locked = redisTemplate.opsForValue()
                .setIfAbsent(lockKey, "1", LOCK_EXPIRE);
        if (Boolean.FALSE.equals(locked)) {
            log.warn("获取锁失败，重复消息 userId={} goodsId={}", userId, goodsId);
            return; // 自动 ACK，丢弃重复消息
        }

        try {
            // 2. 检查是否已秒杀过
            Order existing = orderMapper.selectByUserIdAndGoodsId(userId, goodsId);
            if (existing != null) {
                log.warn("用户重复秒杀 userId={} goodsId={}", userId, goodsId);
                redisTemplate.opsForValue().set(resultKey, "DUPLICATE");
                return;
            }

            // 3. MySQL 行锁扣库存
            int affected = goodsMapper.deductStock(goodsId);
            if (affected == 0) {
                log.warn("MySQL库存不足 userId={} goodsId={}", userId, goodsId);
                redisTemplate.opsForValue().set(resultKey, "SOLD_OUT");
                return;
            }

            // 4. 创建订单
            Order order = new Order();
            order.setUserId(userId);
            order.setGoodsId(goodsId);
            order.setStatus(1);
            order.setCreateTime(LocalDateTime.now());
            orderMapper.insert(order);

            // 5. 秒杀结果写入 Redis
            redisTemplate.opsForValue().set(resultKey, "SUCCESS:" + order.getId());
            log.info("秒杀成功 userId={} goodsId={} orderId={}", userId, goodsId, order.getId());

        } catch (Exception e) {
            log.error("消费秒杀消息异常 userId={} goodsId={}", userId, goodsId, e);
            redisTemplate.delete(lockKey); // 释放锁，让重试可以重新获取
            throw new RuntimeException("秒杀消费失败，触发重试", e);
        } finally {
            redisTemplate.delete(lockKey);
        }
    }
}
