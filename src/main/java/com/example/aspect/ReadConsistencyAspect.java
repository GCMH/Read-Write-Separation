package com.example.aspect;

import com.example.manager.ReadConsistencyManager;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;

/**
 * 读一致性注解，用于标识当读请求的一致性级别
 */
@Slf4j
@Aspect
@Component
public class ReadConsistencyAspect {

    @Pointcut("@annotation(com.example.annotation.ReadSelfWrite)")
    public void readSelfWritePointCut() {
    }

    @Before(value = "readSelfWritePointCut()")
    public void readSelfWritePoint(JoinPoint joinPoint) throws Throwable {
        //对于标注了读之所写的接口，上下文中设置对应属性
        ReadConsistencyManager.setReadSelfWrite();
    }


    @Pointcut("@annotation(com.example.annotation.MonotonicRead)")
    public void monotonicReadPointCut() {
    }

    @Before(value = "monotonicReadPointCut()")
    public void monotonicReadPoint(JoinPoint joinPoint) throws Throwable {
        //对于标注了读之所写的接口，上下文中设置对于属性
        ReadConsistencyManager.setMonotonicRead();
    }

}
