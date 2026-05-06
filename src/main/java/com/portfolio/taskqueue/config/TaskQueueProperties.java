package com.portfolio.taskqueue.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "task.queue")
public record TaskQueueProperties(
        long schedulerIntervalMs,
        int maxBatchSize,
        long processingDelayMinMs,
        long processingDelayMaxMs,
        double successProbability) {}
