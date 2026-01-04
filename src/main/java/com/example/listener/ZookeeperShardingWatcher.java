package com.example.listener;

import com.example.service.BinlogPositionService;
import lombok.extern.slf4j.Slf4j;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.cache.ChildData;
import org.apache.curator.framework.recipes.cache.CuratorCache;
import org.apache.curator.framework.recipes.cache.CuratorCacheListener;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
public class ZookeeperShardingWatcher implements DisposableBean {

    private static final String ACTIVE_VERSION_PATH = "/metadata/logic_db/active_version";

    private final CuratorFramework curatorFramework;
    private final ZookeeperCurrentVersionInfoHolder zookeeperCurrentVersionInfoHolder;
    private CuratorCache curatorCache;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    public ZookeeperShardingWatcher(CuratorFramework curatorFramework, ZookeeperCurrentVersionInfoHolder zookeeperCurrentVersionInfoHolder) {
        this.curatorFramework = curatorFramework;
        this.zookeeperCurrentVersionInfoHolder = zookeeperCurrentVersionInfoHolder;
    }


    @PostConstruct
    public void registerWatcher() throws Exception {
        ensurePath();
        curatorCache = CuratorCache.build(curatorFramework, ACTIVE_VERSION_PATH);
        CuratorCacheListener listener = CuratorCacheListener.builder()
                .forInitialized(this::readCurrentValue)
                .forCreates(childData -> handleChange(childData))
                .forChanges((oldData, data) -> handleChange(data))
                .forDeletes(oldData -> handleChange(null))
                .build();
        curatorCache.listenable().addListener(listener);
        curatorCache.start();
        log.info("ZooKeeper watcher registered for path {}", ACTIVE_VERSION_PATH);
    }

    @PostConstruct
    public void initDataSource() {
        byte[] versionData = null;
        try {
            versionData = curatorFramework.getData().forPath("/metadata/logic_db/active_version");
            if (versionData != null) {
                String activeVersion = new String(versionData, StandardCharsets.UTF_8);
                Set<String> zookeeperCurrentVersionDBNames = getZookeeperCurrentVersionDBNames(activeVersion);
                this.zookeeperCurrentVersionInfoHolder.updateCurrentDataSourceNames(zookeeperCurrentVersionDBNames);
            }
        } catch (Exception e) {
            log.info("initDataSource error", e);
        }
    }

    private void ensurePath() throws Exception {
        if (curatorFramework.checkExists().forPath(ACTIVE_VERSION_PATH) == null) {
            curatorFramework.create().creatingParentsIfNeeded().forPath(ACTIVE_VERSION_PATH, new byte[0]);
        }
    }

    private void readCurrentValue() {
        try {
            ChildData data = curatorFramework.checkExists().forPath(ACTIVE_VERSION_PATH) == null
                    ? null
                    : new ChildData(ACTIVE_VERSION_PATH, null, curatorFramework.getData().forPath(ACTIVE_VERSION_PATH));
            handleChange(data);
        } catch (Exception e) {
            log.warn("Failed to read current active_version", e);
        }
    }

    private void handleChange(ChildData childData) {
        String value = childData == null || childData.getData() == null
                ? ""
                : new String(childData.getData(), StandardCharsets.UTF_8);
        zookeeperCurrentVersionInfoHolder.updateVersion(value);
        log.info("ShardingSphere active_version changed to '{}'", value);
        executeCustomLogic(value);
    }

    private void executeCustomLogic(String activeVersion) {

        // 根据activeVersion获取指定配置路径下的数据源名称
        Set<String> currentVersionDataSourceNames = getZookeeperCurrentVersionDBNames(activeVersion);
        log.info("current version ={}: dataSourceNames={}", activeVersion, currentVersionDataSourceNames);

        HashOperations<String, String, String> redisMap = redisTemplate.<String, String>opsForHash();
        // 获取redis中slavesPositionInfo的所有key
        Set<String> dateSourceNamedateSourceName = redisMap.keys(BinlogPositionService.slavesPositionInfoCachePreKey);
        // 更新当前zookeeper资源明
        this.zookeeperCurrentVersionInfoHolder.updateCurrentDataSourceNames(currentVersionDataSourceNames);
        if (dateSourceNamedateSourceName != null) {
            for (String key : dateSourceNamedateSourceName) {
                if (!currentVersionDataSourceNames.contains(key)) {
                    // 删除redis中slavesPositionInfo下存在但dataSourceNames不包含的key对应数据
                    redisMap.delete("slavesPositionInfo", key);
                    log.info("Removed stale key '{}' from slavesPositionInfo in Redis", key);
                }
            }
        }
    }

    private Set<String> getZookeeperCurrentVersionDBNames(String activeVersion) {
        Set<String> dataSourceNames = new HashSet<>();
        try {
            // 构建数据源zookeeper路径
            String dataSourcePath = String.format("/metadata/logic_db/versions/%s/dataSources", activeVersion);
            // 从zookeeper读取原始yaml数据
            byte[] data = curatorFramework.getData().forPath(dataSourcePath);
            if (data != null) {
                String yamlStr = new String(data, StandardCharsets.UTF_8);
                // 用snakeyaml解析yaml，获取顶级key集合
                org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml();
                Object yamlObj = yaml.load(yamlStr);
                if (yamlObj instanceof Map) {
                    Map<?, ?> yamlMap = (Map<?, ?>) yamlObj;
                    for (Object key : yamlMap.keySet()) {
                        if (key != null) {
                            dataSourceNames.add(key.toString());
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to resolve data source names for version '{}'", activeVersion, ex);
        }
        return dataSourceNames;
    }


    @Override
    public void destroy() {
        if (curatorCache != null) {
            curatorCache.close();
        }
    }
}

