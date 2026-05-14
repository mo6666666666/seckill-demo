package com.example.seckill.mapper;

import com.example.seckill.entity.Goods;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface GoodsMapper {

    Goods selectById(@Param("id") Long id);

    List<Goods> selectAll();

    int deductStock(@Param("id") Long id);
}
