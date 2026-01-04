package com.example.aspect;

import com.example.manager.UserManager;
import com.example.entity.BinlogPosition;
import com.example.service.BinlogPositionService;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 缓存用户当前点位
 * 用户写入操作后，记录用户写入后的点位信息。
 * 用于解决读之所写。
 */
@Slf4j
@Aspect
@Component
public class CacheUserBinlogPositionAspect {

    @Autowired
    private BinlogPositionService binLogService;

    @Pointcut("@annotation(com.example.annotation.CacheUserBinlogPosition)")
    public void cacheUserMasterPositionCut() {
    }

    @AfterReturning(pointcut = "cacheUserMasterPositionCut()", returning = "result")
    public Object cacheMasterPosition(JoinPoint joinPoint, Object result) throws Throwable {
        String uid = UserManager.getUid();

        // 注册事务同步回调
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        // 在事务提交后执行
                        try {
                            //获取主库点位
                            BinlogPosition masterDBPosition = binLogService.getMasterBinLogPoint();
                            //缓存当前用户主库点位
                            binLogService.cacheUserBinlogPosition(uid, masterDBPosition);
                        } catch (Exception e) {
                            log.error("记录binlog点位失败", e);
                        }
                    }
                }
        );

        return result;
    }
}
