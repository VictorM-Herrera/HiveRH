package com.HiveGroup.HiveRH.Common.Maintenance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "hiverh.demo-reset", name = "enabled", havingValue = "true")
class DemoDataResetScheduler {
    private final DemoDataResetService resetService;

    @Scheduled(cron = "${hiverh.demo-reset.cron}", zone = "${hiverh.demo-reset.zone}")
    public void resetDaily() {
        resetService.restoreBaseline();
        log.info("Demo database baseline restored");
    }
}
