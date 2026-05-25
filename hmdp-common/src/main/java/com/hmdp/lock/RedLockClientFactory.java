package com.hmdp.lock;

import lombok.extern.slf4j.Slf4j;
import org.redisson.Redisson;
import org.redisson.RedissonRedLock;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;

/**
 * 为 RedLock 创建多个独立 RedissonClient，每个连接一个 Redis 节点。
 * 懒加载：避免 Spring 启动时因 RedLock 节点未就绪而长时间阻塞。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "hmdp.lock.redlock", name = "enabled", havingValue = "true")
public class RedLockClientFactory {

    private final LockProperties lockProperties;
    private final List<RedissonClient> clients = new ArrayList<>();
    private volatile boolean initialized;

    public RedLockClientFactory(LockProperties lockProperties) {
        this.lockProperties = lockProperties;
    }

    private synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        LockProperties.RedLock cfg = lockProperties.getRedlock();
        for (String node : cfg.getNodes()) {
            clients.add(Redisson.create(
                    RedissonConfigHelper.singleServerConfig(node, cfg.getPassword())));
        }
        initialized = true;
        log.info("RedLock clients initialized, node count={}", clients.size());
    }

    public RLock getRedLock(String lockKey) {
        ensureInitialized();
        if (clients.isEmpty()) {
            throw new IllegalStateException("RedLock nodes not configured");
        }
        RLock[] locks = clients.stream()
                .map(client -> client.getLock(lockKey))
                .toArray(RLock[]::new);
        return new RedissonRedLock(locks);
    }

    public boolean isEnabled() {
        return !lockProperties.getRedlock().getNodes().isEmpty();
    }

    @PreDestroy
    public void shutdown() {
        for (RedissonClient client : clients) {
            client.shutdown();
        }
    }
}
