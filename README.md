# seckill-demo

秒杀系统 Demo，基于 **Spring Boot 3.4.x + JDK 17 + Redis + RabbitMQ + MyBatis + MySQL + Redisson**。

## 技术架构

```
                     ┌──────────────┐
                     │   用户请求    │
                     └──────┬───────┘
                            │ POST/GET /seckill?userId=1&goodsId=1
                            ▼
               ┌────────────────────────┐
               │   @RateLimit 限流       │  ← 亮点2：滑动窗口，同一用户1秒1次
               └───────────┬────────────┘
                           │
                           ▼
               ┌────────────────────────┐
               │   BloomFilter 校验      │  ← 亮点3：商品不存在直接拒绝
               └───────────┬────────────┘
                           │
                           ▼
               ┌────────────────────────┐
               │   Lua 脚本原子扣库存    │  ← 亮点1：Redis 原子预减
               └───────────┬────────────┘
                           │
              ┌────────────┴────────────┐
              │     库存不足？            │
              ├────────────┬────────────┤
              │    是       │    否      │
              ▼            ▼            │
         "已售罄"    RabbitMQ 入队       │
                    "排队中"             │
                         │              │
                         ▼              │
              ┌─────────────────────┐   │
              │  Redis 分布式锁      │  ← 亮点4：SET NX EX 防重复
              └──────────┬──────────┘   │
                         │              │
                         ▼              │
              ┌─────────────────────┐   │
              │  MySQL 行锁扣库存    │   │
              │  创建订单            │   │
              │  结果写入 Redis       │   │
              │  自动 ACK            │   │
              └──────────┬──────────┘   │
                         │              │
                    ┌────┴────┐         │
                    │ 消费失败？│         │
                    └────┬────┘         │
                    是    │    否       │
                    ▼    │    ▼        │
              重试(最多3次)│  完成       │
                    │    │             │
               3次都失败   │             │
                    │    │             │
                    ▼    │             │
              ┌──────────────┐         │
              │  死信队列     │  ← 亮点6：DLX + 告警表
              └──────────────┘         │
                                       │
              ┌────────────────────────┘
              │
              ▼
   ┌──────────────────────┐
   │  @Scheduled 定时同步  │  ← 亮点5：每5分钟 Redis/MySQL 对账
   └──────────────────────┘
```

## 六大亮点

| # | 亮点 | 技术方案 |
|---|------|---------|
| 1 | **Lua 脚本原子扣库存** | `EVAL` 执行 GET→判断→DECR→返回剩余，Redis 单线程保证原子性 |
| 2 | **接口限流（用户维度）** | 自定义 `@RateLimit` 注解 + AOP 切面 + Redis ZSET 滑动窗口 |
| 3 | **布隆过滤器防缓存穿透** | Redisson `RBloomFilter`，启动时加载商品ID，穿透请求直接拦截 |
| 4 | **分布式锁防重复下单** | `SET NX EX` 实现 `lock:order:{userId}:{goodsId}`，10s 过期 |
| 5 | **定时任务库存同步** | `@Scheduled` 每5分钟对比 Redis/MySQL 库存，不一致告警+修正 |
| 6 | **死信队列+消费重试** | 消费失败最多重试 3 次（指数退避），仍失败入 DLX → 告警表 |

### 防超卖五层保障

| 层级 | 机制 | 说明 |
|------|------|------|
| 接口层 | `@RateLimit` 滑动窗口限流 | 同一用户 1 秒最多 1 次 |
| 缓存层 | Lua 脚本原子扣库存 | `GET + DECR` 原子执行，售罄返回 -1 |
| 消息层 | Redis 分布式锁 | `lock:order:{userId}:{goodsId}` 防重复消费 |
| 数据库层 | MySQL 行锁 `WHERE stock > 0` | 最终防线，杜绝超卖 |
| 运维层 | `@Scheduled` 定时对账 | 每 5 分钟修正 Redis 库存 |

## 项目结构

```
seckill-demo
├── pom.xml
└── src/main
    ├── java/com/example/seckill
    │   ├── SeckillApplication.java
    │   ├── annotation
    │   │   └── RateLimit.java                 # @RateLimit 限流注解
    │   ├── aop
    │   │   └── RateLimitAspect.java           # 限流 AOP 切面
    │   ├── common
    │   │   ├── R.java                         # 统一返回结果
    │   │   └── GlobalExceptionHandler.java    # 全局异常处理
    │   ├── component
    │   │   ├── BloomFilterInitializer.java    # 布隆过滤器初始化
    │   │   ├── StockPreloader.java            # 库存预热
    │   │   └── StockSyncScheduler.java        # 定时库存同步
    │   ├── config
    │   │   └── RedisConfig.java               # Redis 序列化配置
    │   ├── controller
    │   │   └── SeckillController.java
    │   ├── dto
    │   │   ├── SeckillMessage.java            # RabbitMQ 消息体
    │   │   └── SeckillResult.java             # 秒杀响应
    │   ├── entity
    │   │   ├── Goods.java                     # 商品实体
    │   │   └── Order.java                     # 订单实体
    │   ├── mapper
    │   │   ├── GoodsMapper.java
    │   │   └── OrderMapper.java
    │   ├── mq
    │   │   ├── RabbitMQConfig.java            # 队列/交换机/DLX 声明
    │   │   ├── SeckillConsumer.java           # 秒杀消费者
    │   │   └── DeadLetterConsumer.java        # 死信消费者
    │   └── service
    │       └── SeckillService.java            # 秒杀核心逻辑
    └── resources
        ├── application.yml
        ├── mapper
        │   ├── GoodsMapper.xml
        │   └── OrderMapper.xml
        └── sql
            └── schema.sql                     # 建表（含 seckill_alert）
```

## 本地运行

### 1. 环境要求

- JDK 17+
- MySQL 8.0
- Redis（默认 localhost:6379）
- RabbitMQ（默认 localhost:5672）

### 2. 初始化数据库

```bash
mysql -u root -p < src/main/resources/sql/schema.sql
```

会创建 `seckill` 库、`goods`、`seckill_order`、`seckill_alert` 三张表，并插入测试商品。

### 3. 配置确认

确保 `application.yml` 中的连接信息一致：

- MySQL: `localhost:3306 / root / root`
- Redis: `localhost:6379`
- RabbitMQ: `localhost:5672 / guest / guest`

### 4. 启动

```bash
mvn spring-boot:run
```

启动日志示例：
```
开始预热秒杀库存到Redis...
预热商品[1] 库存: 100
库存预热完成，共加载 1 个商品
开始初始化布隆过滤器...
布隆过滤器初始化完成，已加载 1 个商品ID
```

## 接口测试

### 发起秒杀

```bash
curl -X POST "http://localhost:8080/seckill?userId=1&goodsId=1"
```

**响应码一览：**

| code | message | 触发场景 |
|------|---------|---------|
| 0 | 排队中 | Redis 预减库存成功，消息已入队 |
| 1 | 已售罄 | Redis 库存不足 |
| 2 | 秒杀成功 | 消费者处理完成（前端轮询获取） |
| 3 | 请勿重复秒杀 | 重复下单 |
| 4 | 商品不存在 | 布隆过滤器拦截 |
| 429 | 操作过于频繁 | 触发限流 |

### 查询秒杀结果

```bash
redis-cli GET "seckill:result:1:1"
# SUCCESS:1    → 秒杀成功，订单ID=1
# SOLD_OUT     → 库存不足
# DUPLICATE    → 重复秒杀
```

### 压测

```bash
# Apache Bench
ab -n 1000 -c 100 "http://localhost:8080/seckill?userId=1&goodsId=1"

# wrk
wrk -t4 -c100 -d10s "http://localhost:8080/seckill?userId=1&goodsId=1"
```

## Redis Key 一览

| Key | 值 | 说明 |
|-----|-----|------|
| `seckill:stock:{goodsId}` | 数字 | 商品库存 |
| `seckill:result:{userId}:{goodsId}` | `SUCCESS:订单号` / `SOLD_OUT` / `DUPLICATE` | 秒杀结果 |
| `lock:order:{userId}:{goodsId}` | `1` | 分布式锁（10s 过期） |
| `bloom:goods` | 布隆过滤器数据 | Redisson 管理 |
| `rate:limit:{userId}` | ZSET | 滑动窗口限流记录 |
