package com.hmdp.lock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DistributedLockTemplateTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private LockMetrics lockMetrics;
    @Mock
    private SimpleRedisLockFactory simpleRedisLockFactory;

    private DistributedLockTemplate template;
    private LockProperties properties;

    @BeforeEach
    void setUp() {
        properties = new LockProperties();
        properties.setDefaultWaitMs(1000);
        properties.setDefaultLeaseMs(-1);
        ObjectProvider<RedLockClientFactory> redLockProvider = mock(ObjectProvider.class);
        template = new DistributedLockTemplate(redissonClient, properties, lockMetrics,
                simpleRedisLockFactory, redLockProvider);
    }

    @Test
    void executeReentrantLockRunsSupplier() throws InterruptedException {
        RLock lock = mock(RLock.class);
        when(redissonClient.getLock("lock:order:user:1")).thenReturn(lock);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);

        AtomicBoolean executed = new AtomicBoolean(false);
        String result = template.execute(LockRequest.reentrant("lock:order:user:1"), () -> {
            executed.set(true);
            return "ok";
        });

        assertEquals("ok", result);
        assertTrue(executed.get());
        verify(lock).unlock();
    }

    @Test
    void tryRunReturnsFalseWhenLockNotAcquired() throws InterruptedException {
        RLock lock = mock(RLock.class);
        when(redissonClient.getFairLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(false);

        LockRequest request = LockRequest.builder()
                .type(LockType.FAIR)
                .key("bloom:rebuild:SHOP")
                .waitTimeMs(0)
                .build();
        boolean ok = template.tryRun(request, () -> {
        });
        assertTrue(!ok);
    }
}
