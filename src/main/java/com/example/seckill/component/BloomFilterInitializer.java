package com.example.seckill.component;

import com.example.seckill.entity.Goods;
import com.example.seckill.mapper.GoodsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class BloomFilterInitializer implements ApplicationRunner {

    private final RedissonClient redissonClient;
    private final GoodsMapper goodsMapper;

    public static final String BLOOM_KEY = "bloom:goods";
    private RBloomFilter<Long> bloomFilter;

    @Override
    public void run(ApplicationArguments args) {
        log.info("开始初始化布隆过滤器...");
        bloomFilter = redissonClient.getBloomFilter(BLOOM_KEY);

        // 预计 10000 个商品，误判率 0.01
        bloomFilter.tryInit(10000L, 0.01);

        List<Goods> goodsList = goodsMapper.selectAll();
        for (Goods goods : goodsList) {
            bloomFilter.add(goods.getId());
        }
        log.info("布隆过滤器初始化完成，已加载 {} 个商品ID", goodsList.size());
    }

    /** 判断商品ID是否可能存在 */
    public boolean mightContain(Long goodsId) {
        RBloomFilter<Long> bf = bloomFilter != null ? bloomFilter
                : redissonClient.getBloomFilter(BLOOM_KEY);
        return bf.contains(goodsId);
    }
}
