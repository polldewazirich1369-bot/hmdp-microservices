package com.hmdp.lock;

/**
 * 获取分布式锁失败时抛出。
 */
public class LockAcquireException extends RuntimeException {

    public LockAcquireException(String message) {
        super(message);
    }

    public LockAcquireException(String message, Throwable cause) {
        super(message, cause);
    }
}
