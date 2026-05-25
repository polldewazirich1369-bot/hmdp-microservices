package com.hmdp.lock;

import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;

/**
 * Redisson 连接参数：短超时、少重试，避免基础设施未就绪时长时间阻塞。
 */
public final class RedissonConfigHelper {

    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int COMMAND_TIMEOUT_MS = 3000;
    private static final int RETRY_ATTEMPTS = 2;
    private static final int RETRY_INTERVAL_MS = 500;

    private RedissonConfigHelper() {
    }

    public static SingleServerConfig applyFastTimeouts(SingleServerConfig server) {
        return server
                .setConnectTimeout(CONNECT_TIMEOUT_MS)
                .setTimeout(COMMAND_TIMEOUT_MS)
                .setRetryAttempts(RETRY_ATTEMPTS)
                .setRetryInterval(RETRY_INTERVAL_MS);
    }

    public static Config singleServerConfig(String address, String password) {
        Config config = new Config();
        SingleServerConfig server = config.useSingleServer().setAddress(address);
        if (password != null && !password.isEmpty()) {
            server.setPassword(password);
        }
        applyFastTimeouts(server);
        return config;
    }
}
