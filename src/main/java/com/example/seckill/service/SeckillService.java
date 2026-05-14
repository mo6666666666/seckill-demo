package com.example.seckill.service;

import com.example.seckill.component.BloomFilterInitializer;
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
    private final BloomFilterInitializer bloomFilterInitializer;

    private static final String LUA_DEDUCT_STOCK =
            "local key = KEYS[1] " +
            "local stock = tonumber(redis.call('get', key) or 0) " +
            "if stock <= 0 then return -1 end " +
            "redis.call('decr', key) " +
            "local remain = tonumber(redis.call('get', key) or 0) " +
            "return remain";

    private static final String RESULT_KEY_PREFIX = "seckill:result:";

    public SeckillResult seckill(Long userId, Long goodsId) {
        // 1. 检查是否已有秒杀结果
        String resultKey = RESULT_KEY_PREFIX + userId + ":" + goodsId;
        Object existingResult = redisTemplate.opsForValue().get(resultKey);
        if (existingResult != null) {
            log.info("用户已参与过秒杀 userId={} goodsId={} result={}", userId, goodsId, existingResult);
            return SeckillResult.duplicate();
        }

        // 2. 布隆过滤器防缓存穿透：商品不存在直接返回
        if (!bloomFilterInitializer.mightContain(goodsId)) {
            log.warn("商品不存在 goodsId={}", goodsId);
            return SeckillResult.productNotExists();
        }

        // 3. Lua 脚本原子性预减库存
        String stockKey = StockPreloader.STOCK_KEY_PREFIX + goodsId;
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(LUA_DEDUCT_STOCK, Long.class);
        Long remain = redisTemplate.execute(script, Collections.singletonList(stockKey));

        if (remain == null || remain == -1) {
            log.info("秒杀失败，库存不足 userId={} goodsId={}", userId, goodsId);
            return SeckillResult.soldOut();
        }
        log.info("Redis预减库存成功 userId={} goodsId={} 剩余库存={}", userId, goodsId, remain);

        // 4. 库存预减成功，发送订单消息到 RabbitMQ
        SeckillMessage message = new SeckillMessage(userId, goodsId);
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, RabbitMQConfig.ROUTING_KEY, message);
        log.info("秒杀请求已入队 userId={} goodsId={}", userId, goodsId);

        return SeckillResult.queued();
    }
}
