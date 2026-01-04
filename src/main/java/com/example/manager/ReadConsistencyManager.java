package com.example.manager;

import lombok.Setter;

@Setter
public class ReadConsistencyManager {

    private boolean readSelfWrite;

    private boolean monotonicRead;

    private static final ThreadLocal<Boolean> READ_CONSISTENCY_MANAGER_THREAD_LOCAL = new ThreadLocal<>();

    private static final ThreadLocal<Boolean> MONOTONIC_READ_THREAD_LOCAL = new ThreadLocal<>();

    /**
     * 读隔离级别设置为读之所写
     */
    public static void setReadSelfWrite() {
        READ_CONSISTENCY_MANAGER_THREAD_LOCAL.set(true);
    }

    /**
     * 判断当前请求是否要求读之所写
     * @return
     */
    public static boolean readSelfWrite() {
        return READ_CONSISTENCY_MANAGER_THREAD_LOCAL.get() != null && READ_CONSISTENCY_MANAGER_THREAD_LOCAL.get();
    }


    /**
     * 读隔离级别设置为单调读
     */
    public static void setMonotonicRead() {
        MONOTONIC_READ_THREAD_LOCAL.set(true);
    }

    /**
     * 判断当前请求是否要求单调读
     * @return
     */
    public static boolean monotonicRead() {
        return MONOTONIC_READ_THREAD_LOCAL.get() != null && MONOTONIC_READ_THREAD_LOCAL.get();
    }


    public static void clear() {
        READ_CONSISTENCY_MANAGER_THREAD_LOCAL.remove();
        MONOTONIC_READ_THREAD_LOCAL.remove();
    }
}
