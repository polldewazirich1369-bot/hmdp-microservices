package com.hmdp.lock;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RCountDownLatch;
import org.redisson.api.RLock;
import org.redisson.api.RReadWriteLock;
import org.redisson.api.RSemaphore;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 企业级分布式锁模板：统一加锁/释放、租约、指标与异常处理。
 */
@Slf4j
@Component
public class DistributedLockTemplate {

    private final RedissonClient redissonClient;
    private final LockProperties lockProperties;
    private final LockMetrics lockMetrics;
    private final SimpleRedisLockFactory simpleRedisLockFactory;
    private final ObjectProvider<RedLockClientFactory> redLockClientFactory;

    public DistributedLockTemplate(RedissonClient redissonClient,
                                     LockProperties lockProperties,
                                     LockMetrics lockMetrics,
                                     SimpleRedisLockFactory simpleRedisLockFactory,
                                     ObjectProvider<RedLockClientFactory> redLockClientFactory) {
        this.redissonClient = redissonClient;
        this.lockProperties = lockProperties;
        this.lockMetrics = lockMetrics;
        this.simpleRedisLockFactory = simpleRedisLockFactory;
        this.redLockClientFactory = redLockClientFactory;
    }

    public <T> T execute(LockRequest request, Supplier<T> supplier) {
        long start = System.nanoTime();
        LockType type = request.getType();
        boolean acquired = false;
        try {
            acquired = acquireInternal(request);
            if (!acquired) {
                lockMetrics.recordAcquire(type, false);
                throw new LockAcquireException("Failed to acquire lock: type=" + type + ", key=" + request.getKey());
            }
            lockMetrics.recordAcquire(type, true);
            return supplier.get();
        } finally {
            if (acquired) {
                releaseInternal(request);
                lockMetrics.recordHoldTime(type, System.nanoTime() - start);
            }
        }
    }

    public void run(LockRequest request, Runnable runnable) {
        execute(request, () -> {
            runnable.run();
            return null;
        });
    }

    public boolean tryRun(LockRequest request, Runnable runnable) {
        try {
            run(request, runnable);
            return true;
        } catch (LockAcquireException e) {
            return false;
        }
    }

    /** 信号量：非阻塞尝试获取许可 */
    public boolean tryAcquireSemaphore(String key, int permits) {
        RSemaphore semaphore = redissonClient.getSemaphore(key);
        try {
            semaphore.trySetPermits(lockProperties.getSeckillSemaphorePermits());
        } catch (Exception ignored) {
            // 已初始化则忽略
        }
        boolean acquired = semaphore.tryAcquire(permits);
        lockMetrics.recordAcquire(LockType.SEMAPHORE, acquired);
        return acquired;
    }

    public void releaseSemaphore(String key, int permits) {
        RSemaphore semaphore = redissonClient.getSemaphore(key);
        semaphore.release(permits);
    }

    /** 初始化分布式 CountDownLatch（仅首次生效） */
    public void tryInitCountDownLatch(String key, int count) {
        RCountDownLatch latch = redissonClient.getCountDownLatch(key);
        latch.trySetCount(count);
    }

    public void countDownLatch(String key) {
        redissonClient.getCountDownLatch(key).countDown();
    }

    public boolean awaitCountDownLatch(String key, long timeoutMs) throws InterruptedException {
        return redissonClient.getCountDownLatch(key).await(timeoutMs, TimeUnit.MILLISECONDS);
    }

    public long getCountDownLatchCount(String key) {
        return redissonClient.getCountDownLatch(key).getCount();
    }

    public LockRequest withDefaults(LockRequest request) {
        long wait = request.getWaitTimeMs() > 0 ? request.getWaitTimeMs() : lockProperties.getDefaultWaitMs();
        long lease = request.getLeaseTimeMs() != 0 ? request.getLeaseTimeMs() : lockProperties.getDefaultLeaseMs();
        return LockRequest.builder()
                .type(request.getType())
                .key(request.getKey())
                .keys(request.getKeys())
                .waitTimeMs(wait)
                .leaseTimeMs(lease)
                .permits(request.getPermits())
                .build();
    }

    private boolean acquireInternal(LockRequest raw) {
        try {
            LockRequest request = withDefaults(raw);
            LockType type = request.getType();
            long wait = request.waitTime(TimeUnit.MILLISECONDS);
            long lease = request.leaseTime(TimeUnit.MILLISECONDS);

            switch (type) {
                case SIMPLE:
                    long ttlSec = request.getLeaseTimeMs() > 0
                            ? TimeUnit.MILLISECONDS.toSeconds(request.getLeaseTimeMs())
                            : 10;
                    return simpleRedisLockFactory.getLock(stripLockPrefix(request.getKey())).tryLock(ttlSec);
                case REENTRANT:
                    return tryRedissonLock(redissonClient.getLock(request.getKey()), wait, lease);
                case FAIR:
                    return tryRedissonLock(redissonClient.getFairLock(request.getKey()), wait, lease);
                case READ:
                    return tryRedissonLock(readWriteLock(request.getKey()).readLock(), wait, lease);
                case WRITE:
                    return tryRedissonLock(readWriteLock(request.getKey()).writeLock(), wait, lease);
                case MULTI:
                    return tryRedissonLock(buildMultiLock(request.getKeys()), wait, lease);
                case RED_LOCK:
                    return tryRedLock(request.getKey(), wait, lease);
                default:
                    throw new IllegalArgumentException("Unsupported lock type for execute: " + type);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void releaseInternal(LockRequest request) {
        LockType type = request.getType();
        switch (type) {
            case SIMPLE:
                simpleRedisLockFactory.getLock(stripLockPrefix(request.getKey())).unlock();
                break;
            case REENTRANT:
                redissonClient.getLock(request.getKey()).unlock();
                break;
            case FAIR:
                redissonClient.getFairLock(request.getKey()).unlock();
                break;
            case READ:
                readWriteLock(request.getKey()).readLock().unlock();
                break;
            case WRITE:
                readWriteLock(request.getKey()).writeLock().unlock();
                break;
            case MULTI:
                buildMultiLock(request.getKeys()).unlock();
                break;
            case RED_LOCK:
                releaseRedLock(request.getKey());
                break;
            default:
                break;
        }
    }

    private RReadWriteLock readWriteLock(String key) {
        return redissonClient.getReadWriteLock(key);
    }

    private RLock buildMultiLock(List<String> keys) {
        List<RLock> locks = new ArrayList<>();
        for (String key : keys) {
            locks.add(redissonClient.getLock(key));
        }
        return redissonClient.getMultiLock(locks.toArray(new RLock[0]));
    }

    private boolean tryRedissonLock(RLock lock, long waitMs, long leaseMs) throws InterruptedException {
        if (waitMs <= 0 && leaseMs < 0) {
            return lock.tryLock();
        }
        if (waitMs <= 0) {
            return lock.tryLock(leaseMs, TimeUnit.MILLISECONDS);
        }
        if (leaseMs < 0) {
            return lock.tryLock(waitMs, TimeUnit.MILLISECONDS);
        }
        return lock.tryLock(waitMs, leaseMs, TimeUnit.MILLISECONDS);
    }

    private boolean tryRedLock(String key, long waitMs, long leaseMs) throws InterruptedException {
        RedLockClientFactory factory = redLockClientFactory.getIfAvailable();
        if (factory == null || !factory.isEnabled()) {
            log.warn("RedLock not enabled, fallback to RLock on primary node: {}", key);
            return tryRedissonLock(redissonClient.getLock(key), waitMs, leaseMs);
        }
        RLock redLock = factory.getRedLock(key);
        return tryRedissonLock(redLock, waitMs, leaseMs);
    }

    private void releaseRedLock(String key) {
        RedLockClientFactory factory = redLockClientFactory.getIfAvailable();
        if (factory == null || !factory.isEnabled()) {
            redissonClient.getLock(key).unlock();
            return;
        }
        factory.getRedLock(key).unlock();
    }

    /** SimpleRedisLock 内部会加 lock: 前缀，传入时可带或不带 */
    private String stripLockPrefix(String key) {
        if (key != null && key.startsWith("lock:")) {
            return key.substring("lock:".length());
        }
        return key;
    }
}
