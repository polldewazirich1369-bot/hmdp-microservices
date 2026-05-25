package com.hmdp.lock;

/**
 * 分布式锁类型，对应 Redisson 全部锁实现及 SimpleRedisLock。
 */
public enum LockType {
    /** SETNX + Lua 安全释放 */
    SIMPLE,
    /** 可重入锁 RLock */
    REENTRANT,
    /** 公平锁 RFairLock */
    FAIR,
    /** 读锁（读写锁之读） */
    READ,
    /** 写锁（读写锁之写） */
    WRITE,
    /** 信号量 RSemaphore */
    SEMAPHORE,
    /** 倒计时门闩 RCountDownLatch */
    COUNT_DOWN,
    /** 联锁 RMultiLock */
    MULTI,
    /** 红锁 RedissonRedLock（多 Redis 节点） */
    RED_LOCK
}
