package com.dev.backend.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bật thực thi bất đồng bộ ({@link EnableAsync}) cho hệ thống và cấp phát executor riêng
 * phục vụ tự động đẩy thay đổi sản phẩm/giá/ảnh sau khi lưu mà không chặn luồng HTTP.
 */
@Configuration
@EnableAsync
@Slf4j
public class OmnichannelAsyncConfig {

    @Bean(name = "omnichannelAutoSyncExecutor", defaultCandidate = false)
    public ThreadPoolTaskExecutor omnichannelAutoSyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("omni-autosync-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("[OMNI-AUTO-SYNC] Hàng đợi đẩy ngầm đã đầy (queue=200). Bỏ qua tác vụ dư; cờ dirty trong DB vẫn giữ để Đồng bộ ngay xử lý."));
        executor.initialize();
        return executor;
    }
}
