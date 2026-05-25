package com.hmdp.lock;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class LockMetrics {

    private final MeterRegistry meterRegistry;
    private final ConcurrentHashMap<String, Timer> holdTimers = new ConcurrentHashMap<>();

    public LockMetrics(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
    }

    public void recordAcquire(LockType type, boolean success) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter("hmdp.lock.acquire",
                "type", type.name().toLowerCase(),
                "result", success ? "success" : "fail")
                .increment();
    }

    public void recordHoldTime(LockType type, long nanos) {
        if (meterRegistry == null) {
            return;
        }
        holdTimers.computeIfAbsent(type.name(), t -> Timer.builder("hmdp.lock.hold.time")
                .tag("type", type.name().toLowerCase())
                .description("Lock hold duration")
                .register(meterRegistry))
                .record(nanos, TimeUnit.NANOSECONDS);
    }
}
