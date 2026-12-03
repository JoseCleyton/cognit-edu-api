package com.cognit.edu.config;

import com.cognit.edu.service.NetworkDashboardConsolidationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@Order(10)
@ConditionalOnProperty(name = "app.dashboard.consolidation.enabled", havingValue = "true", matchIfMissing = true)
public class DashboardConsolidationScheduler implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DashboardConsolidationScheduler.class);

    private final NetworkDashboardConsolidationService consolidationService;

    public DashboardConsolidationScheduler(NetworkDashboardConsolidationService consolidationService) {
        this.consolidationService = consolidationService;
    }

    // Runs after the schema initializer and the demo seeders so tenant tables and data already exist.
    @Override
    public void run(ApplicationArguments args) {
        runSafely();
    }

    @Scheduled(cron = "${app.dashboard.consolidation.cron:0 0 * * * *}")
    public void scheduled() {
        runSafely();
    }

    private void runSafely() {
        try {
            consolidationService.consolidateAllNetworks();
        } catch (RuntimeException exception) {
            log.error("Dashboard consolidation run failed", exception);
        }
    }
}
