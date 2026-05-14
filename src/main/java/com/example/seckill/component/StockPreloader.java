package com.example.seckill.component;

import com.example.seckill.entity.Goods;
import com.example.seckill.mapper.GoodsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockPreloader implements ApplicationRunner {

    private final GoodsMapper goodsMapper;
    private final RedisTemplate<String, Object> redisTemplate;

    public static final String STOCK_KEY_PREFIX = "seckill:stock:";

    @Override
    public void run(ApplicationArguments args) {
        log.info("开始预热秒杀库存到Redis...");
        List<Goods> goodsList = goodsMapper.selectAll();
        for (Goods goods : goodsList) {
            String key = STOCK_KEY_PREFIX + goods.getId();
            redisTemplate.opsForValue().set(key, goods.getStock());
            log.info("预热商品[{}] 库存: {}", goods.getId(), goods.getStock());
        }
        log.info("库存预热完成，共加载 {} 个商品", goodsList.size());
    }
}
