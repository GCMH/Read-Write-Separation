# 数据库读写分离项目

基于 Spring Boot 和 ShardingSphere 实现的高性能数据库读写分离解决方案，支持智能负载均衡和读一致性保证。

## 项目简介

本项目实现了一个完整的数据库读写分离架构，采用一主两从的 MySQL 主从复制模式，通过 ShardingSphere 中间件实现自动路由。项目核心特性包括：

- **读写分离**：写操作自动路由到主库，读操作智能分配到从库
- **Binlog 感知**：基于 MySQL Binlog 位置信息智能选择从库，确保数据一致性
- **读一致性保证**：支持读之所写（Read-Self-Write）和单调读（Monotonic Read）两种一致性级别，及其组合情况。
- **动态配置管理**：集成 ZooKeeper 配置中心，支持配置热更新
- **高可用架构**：支持多从库负载均衡，提升系统吞吐量

## 技术栈

- **框架**：Spring Boot 2.7.18
- **ORM**：MyBatis Plus 3.5.3.1
- **中间件**：Apache ShardingSphere 5.2.1
- **配置中心**：ZooKeeper
- **缓存**：Redis
- **数据库**：MySQL 8.0
- **Java 版本**：JDK 17

## 核心功能

### 1. 读写分离

- 写操作（INSERT、UPDATE、DELETE）自动路由到主库
- 读操作（SELECT）智能分配到从库，支持多从库负载均衡
- 基于 ShardingSphere 的透明代理，业务代码无需修改

### 2. Binlog 感知负载均衡

实现了自定义的 `BinlogAwareLoadBalanceAlgorithm` 负载均衡算法，核心逻辑：

- 定时刷新主从库的 Binlog 位置信息（每 5 秒）
- 根据用户写入时的 Binlog 位置，智能选择已同步该位置的从库
- 如果所有从库都未同步到目标位置，降级到主库读取
- 支持用户点位信息缓存，确保读之所写一致性

### 3. 读一致性保证

#### 读之所写（Read-Self-Write）

通过 `@ReadSelfWrite` 注解标识需要读取自己写入数据的接口：

- 写入操作时记录用户的 Binlog 位置信息到 Redis
- 读取操作时根据用户点位信息选择已同步的从库
- 确保用户能够读取到自己刚写入的数据

#### 单调读（Monotonic Read）

通过 `@MonotonicRead` 注解标识需要单调读的接口：

- 同一用户的读请求路由到同一个从库
- 基于用户 ID 的哈希值进行分区
- 确保用户读取的数据单调递增，不会出现回退

二者组合可是实现读之所写+单调读（Monotonic。

### 4. 动态配置管理

- 集成 ZooKeeper 作为 ShardingSphere 的配置中心
- 监听配置变化，自动更新数据源列表
- 清理过期的 Redis 缓存数据

## 项目结构

```
src/main/java/com/example/
├── annotation/              # 自定义注解
│   ├── CacheUserBinlogPosition.java    # 缓存用户 Binlog 位置注解
│   ├── MonotonicRead.java              # 单调读注解
│   └── ReadSelfWrite.java              # 读之所写注解
├── aspect/                 # AOP 切面
│   ├── CacheUserBinlogPositionAspect.java  # 缓存用户点位切面
│   └── ReadConsistencyAspect.java          # 读一致性切面
├── config/                 # 配置类
│   ├── BinlogAwareLoadBalanceAlgorithm.java  # Binlog 感知负载均衡算法
│   ├── MyBatisPlusConfig.java                # MyBatis Plus 配置
│   └── ZookeeperWatcherConfiguration.java    # ZooKeeper 监听配置
├── controller/             # 控制器
│   ├── ReadWriteTestController.java    # 读写测试接口
│   └── UserController.java             # 用户管理接口
├── entity/                 # 实体类
│   ├── BinlogPosition.java             # Binlog 位置实体
│   └── User.java                       # 用户实体
├── listener/               # 监听器
│   ├── ZookeeperCurrentVersionInfoHolder.java  # ZooKeeper 版本信息持有者
│   └── ZookeeperShardingWatcher.java          # ZooKeeper 配置监听器
├── manager/                # 管理器
│   ├── ReadConsistencyManager.java     # 读一致性管理器
│   └── UserManager.java                # 用户管理器
├── mapper/                 # Mapper 接口
│   └── UserMapper.java
├── service/                # 服务层
│   ├── BinlogPositionService.java      # Binlog 位置服务
│   ├── UserService.java                # 用户服务接口
│   └── impl/
│       └── UserServiceImpl.java        # 用户服务实现
└── MySpringBootApplication.java        # 启动类
```

## 配置说明

### 数据库配置

项目采用一主两从架构：

- **主库（master）**：用于所有写操作
- **从库1（slave1）**：用于读操作负载均衡
- **从库2（slave2）**：用于读操作负载均衡

### ShardingSphere 配置

```yaml
spring:
  shardingsphere:
    mode:
      type: Cluster
      repository:
        type: ZooKeeper
        props:
          namespace: governance_ds
          server-lists: hcf.com:2181
    datasource:
      names: master,slave1,slave2
    rules:
      readwrite-splitting:
        data-sources:
          user-ds:
            static-strategy:
              write-data-source-name: master
              read-data-source-names: slave1,slave2
            load-balancer-name: binlogAware
        load-balancers:
          binlogAware:
            type: BINLOG_AWARE
```

### Redis 配置

Redis 用于缓存：

- 主从库的 Binlog 位置信息（`slavesPositionInfo`）
- 用户的 Binlog 位置信息（`userPositionInfo:{userId}`）

## 使用示例

### 1. 写操作（自动路由到主库）

```java
@PostMapping("/write")
@Transactional
@CacheUserBinlogPosition  // 记录用户写入的 Binlog 位置
public ResponseEntity<Map<String, Object>> testWrite(
    @RequestParam String username,
    @RequestParam String email,
    @RequestParam String phone) {
    User user = new User();
    user.setUsername(username);
    user.setEmail(email);
    user.setPhone(phone);
    userService.save(user);
    return ResponseEntity.ok(response);
}
```

### 2. 读操作（智能路由到从库）

```java
@GetMapping("/read")
@ReadSelfWrite    // 确保读取到自己的写入
@MonotonicRead    // 确保单调读
public ResponseEntity<Map<String, Object>> testRead(
    @RequestParam(required = false) Long userId) {
    List<User> users = userService.list();
    return ResponseEntity.ok(response);
}
```

### 3. 一致性级别说明

- **无注解**：普通读操作，随机分配到从库
- **@ReadSelfWrite**：读之所写，确保读取到自己的写入
- **@MonotonicRead**：单调读，同一用户路由到同一从库
- **@ReadSelfWrite + @MonotonicRead**：同时保证读之所写和单调读

## API 接口

### 用户管理接口

- `POST /api/users` - 创建用户
- `GET /api/users/{id}` - 获取用户
- `GET /api/users` - 获取所有用户
- `PUT /api/users/{id}` - 更新用户
- `DELETE /api/users/{id}` - 删除用户
- `GET /api/users/active` - 获取活跃用户
- `PUT /api/users/{id}/status` - 更新用户状态

### 读写测试接口

- `GET /api/test/health` - 健康检查
- `POST /api/test/write` - 测试写操作
- `GET /api/test/read` - 测试读操作
- `GET /api/test/status` - 获取读写分离状态
- `PUT /api/test/update/{id}` - 测试更新操作

## 核心算法

### Binlog 感知负载均衡算法

1. **点位获取**：定时从主从库获取 Binlog 位置信息
2. **点位比较**：比较 Binlog 文件名和位置，判断从库是否已同步
3. **智能选择**：
   - 如果存在已同步的从库，随机选择一个
   - 如果所有从库都未同步，降级到主库
4. **用户点位缓存**：写入时记录用户点位，读取时根据点位选择从库

### 读一致性策略

- **读之所写**：根据用户写入时的 Binlog 位置，选择已同步的从库
- **单调读**：基于用户 ID 哈希值，固定路由到同一从库
- **组合策略**：先根据读之所写筛选从库，再在筛选结果中固定路由

## 运行要求

### 环境依赖

- JDK 17+
- Maven 3.6+
- MySQL 8.0+（主从复制已配置）
- Redis 6.0+
- ZooKeeper 3.6+

### 启动步骤

1. 配置数据库主从复制
2. 启动 ZooKeeper 服务
3. 启动 Redis 服务
4. 修改 `application.yaml` 中的数据库和中间件连接信息
5. 运行 `MySpringBootApplication` 启动应用

## 注意事项

1. **主从延迟**：项目通过 Binlog 位置比较来保证一致性，但仍需注意主从延迟的影响
2. **点位过期**：用户点位信息在 Redis 中缓存 60 秒，过期后可能降级到主库读取
3. **ZooKeeper 配置**：确保 ZooKeeper 中已配置 ShardingSphere 的元数据信息
4. **用户标识**：当前 `UserManager.getUid()` 返回固定值，生产环境需要从请求上下文中获取真实用户 ID

## 扩展说明

### 自定义负载均衡算法

项目实现了 ShardingSphere 的 `ReadQueryLoadBalanceAlgorithm` 接口，通过 SPI 机制注册：

1. 在 `META-INF/services/org.apache.shardingsphere.readwritesplitting.spi.ReadQueryLoadBalanceAlgorithm` 中注册实现类
2. 在配置文件中指定 `type: BINLOG_AWARE`

### 分库分表

项目配置了基于 `phone` 字段的哈希分表策略（2 个分表），可根据实际需求调整。

## 许可证

本项目仅供学习和研究使用。

