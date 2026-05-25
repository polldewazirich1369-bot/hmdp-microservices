package com.hmdp.lock;

import lombok.Builder;
import lombok.Getter;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Getter
@Builder
public class LockRequest {

    private final LockType type;
    private final String key;
    @Builder.Default
    private final List<String> keys = Collections.emptyList();
    /** 等待获取锁的最大时间（毫秒），0 表示不等待 */
    @Builder.Default
    private final long waitTimeMs = 0;
    /** 锁租约（毫秒），-1 表示 Redisson 看门狗自动续期 */
    @Builder.Default
    private final long leaseTimeMs = -1;
    /** 信号量许可数 / 门闩初始计数 */
    @Builder.Default
    private final int permits = 1;

    public static LockRequest reentrant(String key) {
        return LockRequest.builder().type(LockType.REENTRANT).key(key).build();
    }

    public static LockRequest fair(String key) {
        return LockRequest.builder().type(LockType.FAIR).key(key).build();
    }

    public static LockRequest read(String rwKey) {
        return LockRequest.builder().type(LockType.READ).key(rwKey).build();
    }

    public static LockRequest write(String rwKey) {
        return LockRequest.builder().type(LockType.WRITE).key(rwKey).build();
    }

    public static LockRequest multi(String... keys) {
        return LockRequest.builder().type(LockType.MULTI).keys(java.util.Arrays.asList(keys)).build();
    }

    public static LockRequest redLock(String key) {
        return LockRequest.builder().type(LockType.RED_LOCK).key(key).build();
    }

    public static LockRequest simple(String key, long leaseSeconds) {
        return LockRequest.builder()
                .type(LockType.SIMPLE)
                .key(key)
                .leaseTimeMs(TimeUnit.SECONDS.toMillis(leaseSeconds))
                .build();
    }

    public long waitTime(TimeUnit unit) {
        return unit.convert(waitTimeMs, TimeUnit.MILLISECONDS);
    }

    public long leaseTime(TimeUnit unit) {
        if (leaseTimeMs < 0) {
            return -1;
        }
        return unit.convert(leaseTimeMs, TimeUnit.MILLISECONDS);
    }
}
