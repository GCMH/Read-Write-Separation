package com.example.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "spring.shardingsphere.mode.repository.props")
public class ZookeeperRepositoryProperties {

    private String namespace;
    private String serverLists;
    private int retryIntervalMilliseconds = 500;
    private int maxRetries = 3;
    private int sessionTimeoutMilliseconds = 60000;
    private int connectionTimeoutMilliseconds = 15000;
}

