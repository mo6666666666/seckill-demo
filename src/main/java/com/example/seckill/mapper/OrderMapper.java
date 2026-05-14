package com.example.seckill.mapper;

import com.example.seckill.entity.Order;
import org.apache.ibatis.annotations.Param;

public interface OrderMapper {

    int insert(Order order);

    Order selectByUserIdAndGoodsId(@Param("userId") Long userId, @Param("goodsId") Long goodsId);
}
