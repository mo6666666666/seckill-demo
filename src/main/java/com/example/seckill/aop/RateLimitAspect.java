package com.example.seckill.aop;

import com.example.seckill.annotation.RateLimit;
import com.example.seckill.dto.SeckillResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RateLimitAspect {

    private final RedisTemplate<String, Object> redisTemplate;

    private static final String RATE_LIMIT_KEY_PREFIX = "rate:limit:";

    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        Long userId = extractUserId(joinPoint);
        if (userId == null) {
            return joinPoint.proceed();
        }

        String key = RATE_LIMIT_KEY_PREFIX + userId;
        long now = System.currentTimeMillis();
        long windowStart = now - rateLimit.unit().toMillis(rateLimit.window());

        // 滑动窗口：移除过期记录 + 计数 + 添加当前请求
        Long count = redisTemplate.opsForZSet()
                .count(key, windowStart, now);
        boolean allowed;
        if (count == null) {
            allowed = true;
        } else {
            allowed = count < rateLimit.limit();
        }

        if (!allowed) {
            log.warn("用户请求过于频繁 userId={}", userId);
            return SeckillResult.error(429, "操作过于频繁，请稍后再试");
        }

        // 记录本次请求
        redisTemplate.opsForZSet().add(key, String.valueOf(now), now);
        redisTemplate.expire(key, rateLimit.window() + 1, TimeUnit.SECONDS);

        return joinPoint.proceed();
    }

    private Long extractUserId(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String[] paramNames = signature.getParameterNames();
        Object[] args = joinPoint.getArgs();
        if (paramNames != null && args != null) {
            for (int i = 0; i < paramNames.length && i < args.length; i++) {
                if ("userId".equals(paramNames[i]) && args[i] instanceof Long) {
                    return (Long) args[i];
                }
            }
        }
        return null;
    }
}
