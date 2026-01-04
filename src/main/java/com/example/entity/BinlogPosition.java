package com.example.entity;

import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;

/**
 * Binlog位置信息实体类
 * 用于记录MySQL binlog的file和position信息
 */
public class BinlogPosition implements Comparable<BinlogPosition> {

    /**
     * binlog文件名，例如：mysql-bin.000001
     */
    private String binlogFile;

    /**
     * binlog位置
     */
    private Long position;

    /**
     * 记录时间戳
     */
    private LocalDateTime timestamp;

    public BinlogPosition() {
    }

    public BinlogPosition(String binlogFile, Long position) {
        this.binlogFile = binlogFile;
        this.position = position;
        this.timestamp = LocalDateTime.now();
    }

    public BinlogPosition(String binlogFile, Long position, LocalDateTime timestamp) {
        this.binlogFile = binlogFile;
        this.position = position;
        this.timestamp = timestamp;
    }

    public String getBinlogFile() {
        return binlogFile;
    }

    public void setBinlogFile(String binlogFile) {
        this.binlogFile = binlogFile;
    }

    public Long getPosition() {
        return position;
    }

    public void setPosition(Long position) {
        this.position = position;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }

    /**
     * 比较两个BinlogPosition的大小
     * 比较规则：先比较binlog文件，再比较position
     */
    @Override
    public int compareTo(BinlogPosition other) {
        if (other == null) {
            return 1;
        }

        // 比较binlog文件名
        int fileCompare = this.binlogFile.compareTo(other.binlogFile);
        if (fileCompare != 0) {
            return fileCompare;
        }

        // 文件名相同，比较position
        return Long.compare(this.position, other.position);
    }

    /**
     * 判断当前点位是否大于等于另一个点位
     */
    public boolean isGreaterThanOrEqual(BinlogPosition other) {
        return this.compareTo(other) >= 0;
    }

    /**
     * 判断当前点位是否小于另一个点位
     */
    public boolean isLessThan(BinlogPosition other) {
        return this.compareTo(other) < 0;
    }

    @Override
    public String toString() {
        return "BinlogPosition{" +
                "binlogFile='" + binlogFile + '\'' +
                ", position=" + position +
                ", timestamp=" + timestamp +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        BinlogPosition that = (BinlogPosition) o;

        if (!binlogFile.equals(that.binlogFile)) return false;
        return position.equals(that.position);
    }

    @Override
    public int hashCode() {
        int result = binlogFile.hashCode();
        result = 31 * result + position.hashCode();
        return result;
    }

    public boolean isEffective(){
        return StringUtils.isNotBlank(this.binlogFile) && position != null;
    }
}
