package com.example.seckill.service;

import com.example.seckill.component.StockPreloader;
import com.example.seckill.dto.SeckillMessage;
import com.example.seckill.dto.SeckillResult;
import com.example.seckill.mq.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;

@Slf4j
@Service
@RequiredArgsConstructor
public class SeckillService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final RabbitTemplate rabbitTemplate;

    private static final String LUA_DEDUCT_STOCK =
            "local key = KEYS[1] " +
            "local stock = tonumber(redis.call('get', key) or 0) " +
            "if stock <= 0 then return 0 end " +
            "redis.call('decr', key) " +
            "return 1";

    public SeckillResult seckill(Long userId, Long goodsId) {
        // 1. Lua 脚本原子性预减库存
        String stockKey = StockPreloader.STOCK_KEY_PREFIX + goodsId;
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(LUA_DEDUCT_STOCK, Long.class);
        Long result = redisTemplate.execute(script, Collections.singletonList(stockKey));

        if (result == null || result == 0) {
            log.info("秒杀失败，库存不足 userId={} goodsId={}", userId, goodsId);
            return SeckillResult.soldOut();
        }

        // 2. 库存预减成功，发送订单消息到 RabbitMQ
        SeckillMessage message = new SeckillMessage(userId, goodsId);
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.ROUTING_KEY, message);
        log.info("秒杀请求已入队 userId={} goodsId={}", userId, goodsId);

        return SeckillResult.queued();
    }
}
