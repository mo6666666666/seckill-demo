package com.example.seckill.annotation;

import java.lang.annotation.*;
import java.util.concurrent.TimeUnit;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimit {
    /** 时间窗口内允许的最大请求数 */
    int limit() default 1;

    /** 时间窗口长度 */
    long window() default 1;

    /** 时间单位，默认秒 */
    TimeUnit unit() default TimeUnit.SECONDS;
}
