package com.hmdp.lock;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "hmdp.lock")
public class LockProperties {

    /** 默认等待获取锁时间（毫秒） */
    private long defaultWaitMs = 3000;

    /** 默认租约（毫秒），-1 启用看门狗 */
    private long defaultLeaseMs = -1;

    /** 秒杀全局信号量许可数 */
    private int seckillSemaphorePermits = 100;

    private RedLock redlock = new RedLock();

    @Data
    public static class RedLock {
        private boolean enabled = false;
        private String password = "";
        private List<String> nodes = new ArrayList<>();
    }
}
