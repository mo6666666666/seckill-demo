package com.example.seckill.component;

import com.example.seckill.entity.Goods;
import com.example.seckill.mapper.GoodsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockSyncScheduler {

    private final GoodsMapper goodsMapper;
    private final RedisTemplate<String, Object> redisTemplate;

    /** 每5分钟同步一次 Redis 库存和 MySQL 库存 */
    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void syncStock() {
        log.info("========== 定时任务：库存同步开始 ==========");
        List<Goods> goodsList = goodsMapper.selectAll();
        for (Goods goods : goodsList) {
            String key = StockPreloader.STOCK_KEY_PREFIX + goods.getId();
            Object redisVal = redisTemplate.opsForValue().get(key);
            Integer redisStock = redisVal instanceof Integer
                    ? (Integer) redisVal
                    : null;

            Integer mysqlStock = goods.getStock();

            if (redisStock == null) {
                log.warn("[库存告警] Redis库存不存在 goodsId={}，从MySQL恢复 stock={}", goods.getId(), mysqlStock);
                redisTemplate.opsForValue().set(key, mysqlStock);
            } else if (!redisStock.equals(mysqlStock)) {
                log.warn("[库存告警] 库存不一致 goodsId={} Redis={} MySQL={}，已修正Redis", goods.getId(), redisStock, mysqlStock);
                redisTemplate.opsForValue().set(key, mysqlStock);
            }
        }
        log.info("========== 定时任务：库存同步结束 ==========");
    }
}
