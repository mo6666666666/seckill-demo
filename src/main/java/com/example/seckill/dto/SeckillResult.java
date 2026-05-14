package com.example.seckill.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SeckillResult {
    private Integer code;
    private String message;
    private Object data;

    public static SeckillResult queued() {
        return new SeckillResult(0, "排队中", null);
    }

    public static SeckillResult soldOut() {
        return new SeckillResult(1, "已售罄", null);
    }

    public static SeckillResult success(Object data) {
        return new SeckillResult(2, "秒杀成功", data);
    }

    public static SeckillResult duplicate() {
        return new SeckillResult(3, "请勿重复秒杀", null);
    }
}
