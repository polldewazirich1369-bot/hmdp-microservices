package com.hmdp.config;

import com.hmdp.bloom.BloomFilterManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

@Slf4j
@Component
public class BloomFilterRebuildScheduler {

    @Resource
    private BloomFilterManager bloomFilterManager;

    @Scheduled(cron = "${hmdp.bloom.rebuild-cron}")
    public void scheduledRebuild() {
        log.info("Starting scheduled Bloom filter rebuild");
        bloomFilterManager.rebuildAll();
        log.info("Scheduled Bloom filter rebuild finished");
    }
}
