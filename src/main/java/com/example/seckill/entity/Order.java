package com.example.seckill.entity;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class Order {
    private Long id;
    private Long userId;
    private Long goodsId;
    private Integer status;  // 0-排队中 1-秒杀成功 -1-秒杀失败
    private LocalDateTime createTime;
}
