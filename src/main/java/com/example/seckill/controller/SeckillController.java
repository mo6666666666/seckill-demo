package com.example.seckill.controller;

import com.example.seckill.annotation.RateLimit;
import com.example.seckill.dto.SeckillResult;
import com.example.seckill.service.SeckillService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/seckill")
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillService seckillService;

    @RateLimit(limit = 1, window = 1)
    @RequestMapping(method = {RequestMethod.GET, RequestMethod.POST})
    public SeckillResult seckill(@RequestParam Long userId, @RequestParam Long goodsId) {
        return seckillService.seckill(userId, goodsId);
    }
}
