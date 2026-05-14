# seckill-demo

秒杀系统 Demo，基于 **Spring Boot 3.x + JDK 17 + Redis + RabbitMQ + MyBatis + MySQL**。

## 技术架构

```
                     ┌──────────────┐
                     │   用户请求    │
                     └──────┬───────┘
                            │ POST /seckill?userId=1&goodsId=1
                            ▼
               ┌────────────────────────┐
               │   SeckillController    │
               └───────────┬────────────┘
                           │
                           ▼
               ┌────────────────────────┐
               │    SeckillService      │
               │                        │
               │  ① Lua脚本原子预减     │
               │    Redis库存           │
               │       │                │
               │   库存不足 → 返回"已售罄" │
               │       │                │
               │   库存足够 ↓            │
               │  ② 发送消息到RabbitMQ   │
               │   返回"排队中"          │
               └───────────┬────────────┘
                           │
              ┌────────────▼────────────┐
              │       RabbitMQ          │
              │   seckill.order.queue   │
              └────────────┬────────────┘
                           │
                           ▼
              ┌─────────────────────────┐
              │    SeckillConsumer      │
              │                         │
              │  ③ 检查是否重复秒杀      │
              │  ④ MySQL行锁扣库存       │
              │     UPDATE goods         │
              │     SET stock=stock-1     │
              │     WHERE id=? AND        │
              │     stock>0              │
              │  ⑤ 创建订单              │
              │  ⑥ 结果写入Redis         │
              │  ⑦ 手动ACK               │
              └──────────────────────────┘
                           │
                           ▼
              ┌──────────────────────────┐
              │    前端轮询查询结果       │
              │    Redis key:            │
              │    seckill:result:        │
              │    {userId}:{goodsId}    │
              └──────────────────────────┘
```

### 核心组件

| 组件 | 技术 | 用途 |
|------|------|------|
| Web 层 | Spring Boot 3.4.x | REST 接口 |
| 缓存预减库存 | Redis + Lua | 原子操作预减库存 |
| 削峰填谷 | RabbitMQ | 异步下单，防止数据库压力过大 |
| 持久化 | MySQL 8.0 + MyBatis | 商品/订单存储，行锁防超卖 |
| 序列化 | Jackson | JSON 序列化 |

### 防超卖三层保障

1. **Redis Lua 原子预减** — `GET + DECR` 在服务端原子执行
2. **RabbitMQ prefetch=1** — 消费者每次只取一条消息，避免并发
3. **MySQL 行锁** — `UPDATE ... WHERE stock > 0` 最后防线

## 项目结构

```
seckill-demo
├── pom.xml
└── src/main
    ├── java/com/example/seckill
    │   ├── SeckillApplication.java        # 启动类
    │   ├── common
    │   │   ├── R.java                      # 统一返回结果
    │   │   └── GlobalExceptionHandler.java # 全局异常处理
    │   ├── component
    │   │   └── StockPreloader.java         # 库存预热（启动加载到Redis）
    │   ├── config
    │   │   └── RedisConfig.java            # Redis 序列化配置
    │   ├── controller
    │   │   └── SeckillController.java      # 秒杀接口
    │   ├── dto
    │   │   ├── SeckillMessage.java         # RabbitMQ 消息体
    │   │   └── SeckillResult.java          # 秒杀结果
    │   ├── entity
    │   │   ├── Goods.java                  # 商品实体
    │   │   └── Order.java                  # 订单实体
    │   ├── mapper
    │   │   ├── GoodsMapper.java            # 商品 Mapper 接口
    │   │   └── OrderMapper.java            # 订单 Mapper 接口
    │   ├── mq
    │   │   ├── RabbitMQConfig.java         # 队列/交换机声明
    │   │   └── SeckillConsumer.java        # 秒杀消费者
    │   └── service
    │       └── SeckillService.java         # 秒杀核心逻辑
    └── resources
        ├── application.yml                 # 应用配置
        ├── mapper
        │   ├── GoodsMapper.xml             # 商品 SQL 映射
        │   └── OrderMapper.xml             # 订单 SQL 映射
        └── sql
            └── schema.sql                  # 建表+测试数据
```

## 本地运行

### 1. 环境要求

- JDK 17+
- Maven 3.6+
- MySQL 8.0
- Redis（默认 localhost:6379）
- RabbitMQ（默认 localhost:5672）

### 2. 初始化数据库

执行 `src/main/resources/sql/schema.sql`：

```bash
mysql -u root -p < src/main/resources/sql/schema.sql
```

这会创建 `seckill` 库、`goods` 表和 `seckill_order` 表，并插入一条测试商品。

### 3. 配置确认

确保 `application.yml` 中的连接信息与你本地环境一致：

- MySQL: `localhost:3306 / root / root`
- Redis: `localhost:6379`
- RabbitMQ: `localhost:5672 / guest / guest`

### 4. 启动

```bash
mvn spring-boot:run
```

启动日志中可见库存预热信息：
```
预热商品[1] 库存: 100
库存预热完成，共加载 1 个商品
```

## 接口测试

### 发起秒杀

```bash
curl -X POST "http://localhost:8080/seckill?userId=1&goodsId=1"
```

**响应示例：**

```json
// 排队中
{ "code": 0, "message": "排队中", "data": null }

// 已售罄
{ "code": 1, "message": "已售罄", "data": null }

// 秒杀成功（轮询查询时返回）
{ "code": 2, "message": "秒杀成功", "data": { "orderId": 1 } }

// 重复秒杀
{ "code": 3, "message": "请勿重复秒杀", "data": null }
```

### 查询秒杀结果（Redis 中）

消费者处理完后，结果写入 Redis，key 格式：

```bash
redis-cli GET "seckill:result:1:1"
# 返回: "SUCCESS:1"   (秒杀成功，订单ID=1)
# 返回: "SOLD_OUT"     (库存不足)
# 返回: "DUPLICATE"    (重复秒杀)
```

### 压测模拟

```bash
# Apache Bench
ab -n 1000 -c 100 -p /dev/null "http://localhost:8080/seckill?userId=1&goodsId=1"

# 或者用 wrk
wrk -t4 -c100 -d10s --script=post.lua http://localhost:8080/seckill
```

## Redis Key 一览

| Key | 值 | 说明 |
|-----|-----|------|
| `seckill:stock:{goodsId}` | 数字 | 商品库存（启动预热） |
| `seckill:result:{userId}:{goodsId}` | `SUCCESS:订单号` / `SOLD_OUT` / `DUPLICATE` | 秒杀结果（消费者写入） |
