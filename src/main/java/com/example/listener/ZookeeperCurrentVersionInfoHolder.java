package com.example.listener;

import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class ZookeeperCurrentVersionInfoHolder {

    private final AtomicReference<String> currentVersion = new AtomicReference<>("unknown");

    private final AtomicReference<Set<String>> currentDataSourceNames = new AtomicReference<>(new HashSet<>());

    public void updateVersion(String newVersion) {
        currentVersion.set(newVersion);
    }

    public String getCurrentVersion() {
        return currentVersion.get();
    }



    public void updateCurrentDataSourceNames(Set<String> dataSourceNames) {
        currentDataSourceNames.set(dataSourceNames);
    }

    public Set<String> getCurrentDataSourceNames() {
        return currentDataSourceNames.get();
    }

}

