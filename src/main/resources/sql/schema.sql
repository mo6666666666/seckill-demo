-- 创建数据库
CREATE DATABASE IF NOT EXISTS seckill DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

USE seckill;

-- 商品表
CREATE TABLE IF NOT EXISTS goods (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '商品ID',
    name        VARCHAR(100) NOT NULL COMMENT '商品名称',
    stock       INT          NOT NULL DEFAULT 0 COMMENT '库存数量',
    price       DECIMAL(10,2) NOT NULL COMMENT '商品价格',
    start_time  DATETIME     NOT NULL COMMENT '秒杀开始时间',
    end_time    DATETIME     NOT NULL COMMENT '秒杀结束时间',
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品表';

-- 订单表（seckill_order 避免 order 关键字冲突）
CREATE TABLE IF NOT EXISTS seckill_order (
    id          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '订单ID',
    user_id     BIGINT   NOT NULL COMMENT '用户ID',
    goods_id    BIGINT   NOT NULL COMMENT '商品ID',
    status      TINYINT  NOT NULL DEFAULT 0 COMMENT '订单状态：0-排队中 1-秒杀成功 -1-秒杀失败',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    INDEX idx_user_goods (user_id, goods_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀订单表';

-- 插入测试商品（库存100，秒杀时间跨度一年方便测试）
INSERT INTO goods (name, stock, price, start_time, end_time)
VALUES ('iPhone 16 秒杀测试', 100, 0.01, NOW(), DATE_ADD(NOW(), INTERVAL 365 DAY));

-- 死信告警表
CREATE TABLE IF NOT EXISTS seckill_alert (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '告警ID',
    queue_name   VARCHAR(100) NOT NULL DEFAULT '' COMMENT '来源队列名',
    message_body TEXT         COMMENT '消息内容',
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='死信告警表';
