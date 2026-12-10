package com.shopflow.common.audit;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** WARN khi một use case ở package {@code application} chạy quá ngưỡng (mặc định 200 ms, 11.1). */
@Aspect
public class TimingAspect {

    private static final Logger log = LoggerFactory.getLogger("timing");

    private final long thresholdMs;

    public TimingAspect(long thresholdMs) {
        this.thresholdMs = thresholdMs;
    }

    @Around("execution(public * com.shopflow..application..*(..)) && !within(com.shopflow.common..*)")
    public Object time(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.nanoTime();
        try {
            return pjp.proceed();
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            if (ms > thresholdMs) {
                log.warn("slow use case {} took {} ms", pjp.getSignature().toShortString(), ms);
            }
        }
    }
}
