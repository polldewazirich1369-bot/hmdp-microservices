package com.hmdp.lock.annotation;

import com.hmdp.lock.LockType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DistributedLock {

    LockType type() default LockType.REENTRANT;

    /** SpEL 表达式，解析为锁 key，如 "'bloom:rebuild:all'" */
    String key();

    long waitTimeMs() default -1;

    long leaseTimeMs() default -1;
}
