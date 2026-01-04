package com.example.config;

import org.apache.commons.lang3.StringUtils;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ZookeeperRepositoryProperties.class)
public class ZookeeperWatcherConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    public CuratorFramework curatorFramework(ZookeeperRepositoryProperties properties) {
        ExponentialBackoffRetry retryPolicy = new ExponentialBackoffRetry(
                properties.getRetryIntervalMilliseconds(),
                properties.getMaxRetries());

        CuratorFrameworkFactory.Builder builder = CuratorFrameworkFactory.builder()
                .connectString(properties.getServerLists())
                .retryPolicy(retryPolicy)
                .sessionTimeoutMs(properties.getSessionTimeoutMilliseconds())
                .connectionTimeoutMs(properties.getConnectionTimeoutMilliseconds());

        if (StringUtils.isNotBlank(properties.getNamespace())) {
            builder.namespace(properties.getNamespace());
        }

        return builder.build();
    }
}

