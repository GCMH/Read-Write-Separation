package com.example.service;

import com.alibaba.fastjson2.JSON;
import com.example.context.SpringContext;
import com.example.entity.BinlogPosition;
import com.example.listener.ZookeeperCurrentVersionInfoHolder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.shardingsphere.driver.jdbc.core.connection.ShardingSphereConnection;
import org.apache.shardingsphere.driver.jdbc.core.datasource.ShardingSphereDataSource;
import org.apache.shardingsphere.mode.manager.ContextManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Binlog位置服务
 * 负责获取和比较数据库的binlog位置信息
 */
@Service
@Slf4j
public class BinlogPositionService {

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    @Autowired
    private ZookeeperCurrentVersionInfoHolder zookeeperCurrentVersionInfoHolder;

    private final static String MASTER_DB_NAME = "master";

    /**
     * 获取包含指定点位的从库名称列表
     *
     * @param targetBinlogPosition 指定点位
     * @return
     */
    public List<String> getContainSpecPositionSlave(BinlogPosition targetBinlogPosition) {
        //获取从库连接点位信息
        Map<String, BinlogPosition> cacheSlavePositionInfo = getSlavePositionFromCache();

        //比较从库点位和目标点位，筛选出包含目标点位的从库
        List<String> containsPositionSlaves = cacheSlavePositionInfo.entrySet().stream()
                //筛选出从库点位大于等于目前点位的数据
                .filter(slavePositionInfo -> this.isSlaveCaughtUp(slavePositionInfo.getValue(), targetBinlogPosition))
                .map(Map.Entry::getKey)
                .toList();
        if (CollectionUtils.isEmpty(containsPositionSlaves)) {
            return List.of();
        }

        return containsPositionSlaves;
    }

    /**
     * 判断从库是否已经同步到指定的binlog位置（及从库的点位大于等于指定点位）
     *
     * @param slavePosition  从库当前的binlog位置
     * @param targetPosition 目标binlog位置
     * @return true如果从库位置大于等于目标位置，false否则
     */
    public boolean isSlaveCaughtUp(BinlogPosition slavePosition, BinlogPosition targetPosition) {
        if (slavePosition == null || targetPosition == null) {
            return false;
        }

        return slavePosition.isGreaterThanOrEqual(targetPosition);
    }

    /**
     * redis 从库点位信息缓存前缀
     */
    public final static String slavesPositionInfoCachePreKey = "slavesPositionInfo";

    /**
     * 每500ms刷新从库点位信息
     *
     * @throws SQLException
     */
    @Scheduled(fixedRate = 5000) // 每500ms更新一次
    public void refreshSlavePositon() throws SQLException {
        log.info("zookeeper info ={}", JSON.toJSONString(this.zookeeperCurrentVersionInfoHolder));
        //写入从库点位
        Map<String, Connection> slaveConnection = getSlaveConnection();
        slaveConnection.forEach((slaveName, connection) -> {
            try {
                log.info("slave={} url={}", slaveName, connection.getMetaData().getURL());
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
            BinlogPosition binlogPosition = this.getSlaveBinLogPoint(connection);
            redisTemplate.<String, String>opsForHash().put(slavesPositionInfoCachePreKey, slaveName, JSON.toJSONString(binlogPosition));
        });

        //写入主库点位
        Connection masterConnection = getMasterConnection();
        log.info("masterConnection url={}", masterConnection.getMetaData().getURL());
        BinlogPosition binlogPosition = this.getMasterBinLogPoint(masterConnection);
        redisTemplate.<String, String>opsForHash().put(slavesPositionInfoCachePreKey, MASTER_DB_NAME, JSON.toJSONString(binlogPosition));
    }

    /**
     * 从缓存中获取从库名称及其binlog点位
     *
     * @return
     */
    private Map<String, BinlogPosition> getSlavePositionFromCache() {
        //1.从redis中获取缓存的从库点位信息
        Map<String, String> dbPositionInfo = redisTemplate.<String, String>opsForHash().entries(slavesPositionInfoCachePreKey);

        //2.转换点位对象
        Map<String, BinlogPosition> result = new HashMap<>();
        dbPositionInfo.forEach((key, value) -> {
            result.put(key, JSON.parseObject(value, BinlogPosition.class));
        });
        return result;
    }

    /**
     * 从缓存中获取指定DB的点位信息
     *
     * @param dbName
     * @return
     */
    public BinlogPosition getPositionFromCache(String dbName) {
        String binlogInfo = redisTemplate.<String, String>opsForHash().get(slavesPositionInfoCachePreKey, dbName);
        return JSON.parseObject(binlogInfo, BinlogPosition.class);
    }

    /**
     * 执行SHOW MASTER STATUS获取从库同步点位信息
     *
     * @param connection
     * @return
     */
    private BinlogPosition getMasterBinLogPoint(Connection connection) {
        try (Connection conn = connection;
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW MASTER STATUS")) {

            if (rs.next()) {
                String file = rs.getString("File");
                long position = rs.getLong("Position");
                return new BinlogPosition(file, position);
            }
            throw new RuntimeException("无法获取binlog点位");
        } catch (SQLException e) {
            throw new RuntimeException("获取binlog点位失败", e);
        }
    }

    /**
     * 执行SHOW MASTER STATUS获取从库同步点位信息
     *
     * @param connection
     * @return
     */
    private BinlogPosition getSlaveBinLogPoint(Connection connection) {
        try (Connection conn = connection;
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW SLAVE STATUS")) {

            if (rs.next()) {
                String file = rs.getString("Master_Log_File");
                long position = rs.getLong("Exec_Master_Log_Pos");
                return new BinlogPosition(file, position);
            }
            throw new RuntimeException("无法获取从库binlog点位");
        } catch (SQLException e) {
            throw new RuntimeException("获取从库binlog点位失败", e);
        }
    }

    /**
     * 获取主库点位信息
     *
     * @return
     */
    public BinlogPosition getMasterBinLogPoint() {
        try (Connection conn = this.getMasterConnection();//获取主库连接
             Statement stmt = conn.createStatement();
             //获取主库点位信息
             ResultSet rs = stmt.executeQuery("SHOW MASTER STATUS")) {

            if (rs.next()) {
                String file = rs.getString("File");
                long position = rs.getLong("Position");
                return new BinlogPosition(file, position);
            }
            throw new RuntimeException("无法获取binlog点位");
        } catch (SQLException e) {
            throw new RuntimeException("获取binlog点位失败", e);
        }
    }

    /**
     * 获取主库连接
     *
     * @return
     * @throws SQLException
     */
    private Connection getMasterConnection() throws SQLException {
        Connection conn = SpringContext.getBean(DataSource.class).getConnection();
        if (conn instanceof ShardingSphereConnection) {
            conn = ((ShardingSphereConnection) conn).getContextManager().getDataSourceMap("logic_db").get(MASTER_DB_NAME).getConnection();
        }
        return conn;
    }

    /**
     * 获取所有从库连接
     *
     * @return <从库名称，从库连接>
     * @throws SQLException
     */
    private Map<String, Connection> getSlaveConnection() throws SQLException {
        Map<String, Connection> result = new HashMap<>();
        Connection conn = SpringContext.getBean(DataSource.class).getConnection();
        if (conn instanceof ShardingSphereConnection) {
            ((ShardingSphereConnection) conn).getContextManager().getDataSourceMap("logic_db")
                    .forEach((dataSourceName, dataSource) -> {
                        //非主库连接即为从库连接
                        if (!dataSourceName.equals(MASTER_DB_NAME)
                                //判断当前zookeeper中包含当前资源名称才返回
                                && zookeeperCurrentVersionInfoHolder.getCurrentDataSourceNames().contains(dataSourceName)) {
                            try {
                                result.put(dataSourceName, dataSource.getConnection());
                            } catch (SQLException e) {
                                throw new RuntimeException(e);
                            }
                        }
                    });
        }

        return result;
    }

    /**
     * 用户点位缓存redis key前缀
     */
    String userBinlogPositionInfoPreKey = "userPositionInfo";

    /**
     * 缓存用户当前点位
     *
     * @param uid
     * @param binLoPoint
     */
    public void cacheUserBinlogPosition(String uid, BinlogPosition binLoPoint) {
        redisTemplate.opsForValue().set(userBinlogPositionInfoPreKey + ":" + uid, JSON.toJSONString(binLoPoint));
        redisTemplate.expire(userBinlogPositionInfoPreKey + ":" + uid, Duration.ofSeconds(60));
    }

    /**
     * 获取用户缓存的点位
     *
     * @param uid userId
     * @return 点位信息
     */
    public BinlogPosition getUserPosition(String uid) {
        String userPosition = redisTemplate.opsForValue().get(userBinlogPositionInfoPreKey + ":" + uid);
        if (StringUtils.isBlank(userPosition)) {
            return new BinlogPosition();
        }

        return JSON.parseObject(userPosition, BinlogPosition.class);
    }


    /**
     * 获取知道延迟的从库
     * @return
     */
    public Set<String> getReasonablyDelayedSlave() {
        return null;
    }
}
