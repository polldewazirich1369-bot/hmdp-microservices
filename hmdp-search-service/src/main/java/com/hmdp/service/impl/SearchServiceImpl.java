package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import com.hmdp.api.client.BlogFeignClient;
import com.hmdp.api.client.ShopFeignClient;
import com.hmdp.dto.Result;
import com.hmdp.dto.SearchResultVO;
import com.hmdp.service.ISearchService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

@Slf4j
@Service
public class SearchServiceImpl implements ISearchService {

    @Resource
    private ShopFeignClient shopFeignClient;
    @Resource
    private BlogFeignClient blogFeignClient;

    private final Timer searchLatencyTimer;
    private final Counter searchFailCounter;
    private final Counter searchDegradedCounter;
    private final ExecutorService searchExecutor;
    private final boolean parallelEnabled;

    public SearchServiceImpl(
            MeterRegistry meterRegistry,
            @Value("${hmdp.search.parallel-enabled:true}") boolean parallelEnabled) {
        this.searchLatencyTimer = Timer.builder("hmdp.search.latency")
                .description("Search aggregation latency")
                .register(meterRegistry);
        this.searchFailCounter = Counter.builder("hmdp.search.fail")
                .description("Search requests where all downstream calls failed")
                .register(meterRegistry);
        this.searchDegradedCounter = Counter.builder("hmdp.search.degraded")
                .description("Search requests with partial downstream failure")
                .register(meterRegistry);
        this.searchExecutor = Executors.newFixedThreadPool(16, new SearchThreadFactory());
        this.parallelEnabled = parallelEnabled;
    }

    @Override
    public Result search(String keyword) {
        if (StrUtil.isBlank(keyword)) {
            return Result.fail("search keyword is required");
        }
        Timer.Sample sample = Timer.start();
        try {
            if (parallelEnabled) {
                return searchParallel(keyword);
            }
            return searchSerial(keyword);
        } finally {
            sample.stop(searchLatencyTimer);
        }
    }

    private Result searchParallel(String keyword) {
        CompletableFuture<Result> shopFuture = CompletableFuture.supplyAsync(
                () -> callDownstream("shop", () -> shopFeignClient.searchByName(keyword)), searchExecutor);
        CompletableFuture<Result> blogFuture = CompletableFuture.supplyAsync(
                () -> callDownstream("blog", () -> blogFeignClient.searchByKeyword(keyword)), searchExecutor);
        return mergeResults(shopFuture.join(), blogFuture.join());
    }

    private Result searchSerial(String keyword) {
        Result shopResult = callDownstream("shop", () -> shopFeignClient.searchByName(keyword));
        Result blogResult = callDownstream("blog", () -> blogFeignClient.searchByKeyword(keyword));
        return mergeResults(shopResult, blogResult);
    }

    private Result mergeResults(Result shopResult, Result blogResult) {
        boolean shopOk = isSuccess(shopResult);
        boolean blogOk = isSuccess(blogResult);
        if (!shopOk && !blogOk) {
            searchFailCounter.increment();
            return Result.fail("search service is busy, please retry later");
        }
        if (!shopOk || !blogOk) {
            searchDegradedCounter.increment();
        }

        SearchResultVO vo = new SearchResultVO();
        vo.setShops(extractList(shopResult));
        vo.setBlogs(extractList(blogResult));
        return Result.ok(vo);
    }

    private Result callDownstream(String source, Supplier<Result> supplier) {
        try {
            Result result = supplier.get();
            if (!isSuccess(result)) {
                log.warn("Search downstream returned degraded result: source={}, error={}",
                        source, result == null ? "null" : result.getErrorMsg());
            }
            return result;
        } catch (Exception e) {
            log.warn("Search downstream call failed: source={}", source, e);
            return Result.fail(source + " search unavailable");
        }
    }

    private boolean isSuccess(Result result) {
        return result != null && Boolean.TRUE.equals(result.getSuccess());
    }

    private List<?> extractList(Result result) {
        if (!isSuccess(result) || result.getData() == null) {
            return new ArrayList<>();
        }
        if (result.getData() instanceof List) {
            return (List<?>) result.getData();
        }
        return new ArrayList<>();
    }

    @PreDestroy
    public void shutdown() {
        searchExecutor.shutdown();
    }

    private static class SearchThreadFactory implements ThreadFactory {
        private final AtomicInteger counter = new AtomicInteger();
        private final ClassLoader classLoader = SearchServiceImpl.class.getClassLoader();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "search-agg-" + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setContextClassLoader(classLoader);
            return thread;
        }
    }
}
