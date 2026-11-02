package com.portfolio.taskqueue.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Configurações da fila ({@code task.queue.*}), validadas na inicialização. */
@Validated
@ConfigurationProperties(prefix = "task.queue")
public record TaskQueueProperties(
        @DefaultValue("10000") @Positive long schedulerIntervalMs,
        @DefaultValue("5") @Positive int maxBatchSize,
        @DefaultValue("3") @Min(1) int maxAttempts,
        @DefaultValue("2") @Positive int workerThreads,
        @DefaultValue("2000") @PositiveOrZero long processingDelayMinMs,
        @DefaultValue("5000") @PositiveOrZero long processingDelayMaxMs,
        @DefaultValue("60000") @Positive long processingTimeoutMs,
        @DefaultValue("0.65") @DecimalMin("0.0") @DecimalMax("1.0") double successProbability) {}
