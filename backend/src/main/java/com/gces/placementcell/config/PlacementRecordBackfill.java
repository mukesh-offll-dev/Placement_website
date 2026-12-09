package com.gces.placementcell.config;

import com.gces.placementcell.service.PlacementRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Copies placements that predate the placement_records table into it at startup (selected
 * applications and students marked placed). Idempotent; a failure is logged and never stops the app.
 */
@Slf4j
@Component
@org.springframework.core.annotation.Order(200)
@RequiredArgsConstructor
public class PlacementRecordBackfill implements ApplicationRunner {

    private final PlacementRecordService placementRecordService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            int created = placementRecordService.backfill();
            if (created > 0) {
                log.info("Placement records: added {} from existing placements.", created);
            }
        } catch (RuntimeException e) {
            log.warn("Placement record backfill skipped: {}", e.getMessage());
        }
    }
}
