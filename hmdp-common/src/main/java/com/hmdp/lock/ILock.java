package com.hmdp.lock;

/**
 * 分布式锁统一接口。
 */
public interface ILock {

    /**
     * @param timeoutSec 锁持有超时（秒）
     * @return true 获取成功
     */
    boolean tryLock(long timeoutSec);

    void unlock();
}
