package com.example.seckill.entity;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class Goods {
    private Long id;
    private String name;
    private Integer stock;
    private BigDecimal price;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
}
