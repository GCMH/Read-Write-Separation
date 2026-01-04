package com.example.config;

import com.example.manager.ReadConsistencyManager;
import com.example.manager.UserManager;
import com.example.entity.BinlogPosition;
import com.example.service.BinlogPositionService;
import com.example.singleton.Singleton;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.shardingsphere.infra.context.transaction.TransactionConnectionContext;
import org.apache.shardingsphere.readwritesplitting.spi.ReadQueryLoadBalanceAlgorithm;

import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
public class BinlogAwareLoadBalanceAlgorithm implements ReadQueryLoadBalanceAlgorithm {

    private Properties properties;

    @Override
    public Properties getProps() {
        return this.properties;

    }

    @Override
    public void init(Properties properties) {
        this.properties = properties;
    }

    @Override
    public String getType() {
        return "BINLOG_AWARE";
    }

    /**
     * read query load-balance algorithm.
     * @param name read query logic data source name
     * @param writeDataSourceName name of write data source
     * @param readDataSourceNames names of read data sources
     * @param context context
     * @return
     */
    @Override
    public String getDataSource(String name, String writeDataSourceName, List<String> readDataSourceNames, TransactionConnectionContext context) {
        return this.getDataSource(name, writeDataSourceName, readDataSourceNames);
    }

    /**
     * 选择数据源的核心方法
     *
     * @param name                read query logic data source name
     * @param writeDataSourceName 主库名称
     * @param readDataSourceNames 从库名称列表
     * @return 选择的数据源名称
     */
    public String getDataSource(String name, String writeDataSourceName, List<String> readDataSourceNames) {
        try {

            if (ReadConsistencyManager.readSelfWrite() && ReadConsistencyManager.monotonicRead()) {
                //如果是读之所写+单调读
                //先根据读之所写，获取能读取的库。
                //此时有三种清空
                //1. 存在点位信息，可以找到满足点位的从库，选择从库。
                //2. 存在点位信息，无法找到满足点位的从库，选择主库。
                String dbName = getDb(writeDataSourceName, readDataSourceNames);
                BinlogPositionService binlogPositionService = Singleton.getBinlogPositionServiceInstance();

                //获取当前读取库的点位信息，并缓存
                //后续请求必须大于等于存储的最新点位。
                BinlogPosition specDbPosition = binlogPositionService.getPositionFromCache(dbName);
                binlogPositionService.cacheUserBinlogPosition(UserManager.getUid(), specDbPosition);

                return dbName;
            } else if (ReadConsistencyManager.readSelfWrite()) {
                //2.只要求读之所写
                return getDb(writeDataSourceName, readDataSourceNames);
            } else if (ReadConsistencyManager.monotonicRead()) {
                //3.只要求单调读（根据唯一标识分区即可）
                return readDataSourceNames.get((UserManager.getUid().hashCode() & Integer.MAX_VALUE) % readDataSourceNames.size());
            } else {
                //4.不要求读之所写+单调读
                return loadBalance(readDataSourceNames);
            }
        } finally {
            //清理Thread Local
            ReadConsistencyManager.clear();
        }
    }

    /**
     * 获取大于等于用户当前存储点位信息的从库，如果没有从库满足条件，返回主库。
     * @param writeDataSourceName
     * @param readDataSourceNames
     * @return
     */
    private String getDb(String writeDataSourceName, List<String> readDataSourceNames) {
        //该类被SPI创建，无法通过spring容器注入，所以直接从容器中获取service
        BinlogPositionService binlogPositionService = Singleton.getBinlogPositionServiceInstance();
        //获取用户点位
        BinlogPosition positionInfo = binlogPositionService.getUserPosition(UserManager.getUid());
        //存在有效的点位信息
        if (positionInfo.isEffective()) {
            //可以找到包含指定点位的从库，返回对于从库
            List<String> containsSpecPositionSourceName = binlogPositionService.getContainSpecPositionSlave(positionInfo);
            if (CollectionUtils.isNotEmpty(containsSpecPositionSourceName)) {
                return loadBalance(containsSpecPositionSourceName);
            }

            //没有查询到满足条件的从库，查询主库
            return writeDataSourceName;
        } else {
            //没有点位信息存在两种情况
            //case1 用户没有执行过写操作
            //此时，任选一个从库即可
            //case2 用户执行写操作，但存储的用户点位信息已过期。
            //可将用户点位信息过期时间，设置为主从延迟的三倍。用户点位过期是主从延迟的三倍，过期后一般情况下，从库都同步了对应点位数据。
            //但也可能存在没有同步的情况，此时就需要判断主从同步延时，选取延迟时间小于等于过期时间的从库。
            //或者，将点位信息不设置失效时间，这样始终可以通过点位比较，然后通过定时任务，判断存储的点位信息小于所有从库当前点位就将其清空。
            Set<String> slaveNames = binlogPositionService.getReasonablyDelayedSlave();
            if (CollectionUtils.isNotEmpty(slaveNames)) {
                return loadBalance(readDataSourceNames);
            }

            //没有符合条件的，降级主库。
            return writeDataSourceName;
        }
    }

    /**
     * 负载均衡策略随机选择
     *
     * @param readDataSourceNames
     * @return
     */
    private String loadBalance(List<String> readDataSourceNames) {
        return readDataSourceNames.get(ThreadLocalRandom.current().nextInt(readDataSourceNames.size()));
    }

}
