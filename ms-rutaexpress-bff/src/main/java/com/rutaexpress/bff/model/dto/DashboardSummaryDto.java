package com.rutaexpress.bff.model.dto;

import java.time.Instant;
import java.util.List;

public record DashboardSummaryDto(
        String role,
        String greeting,
        Instant generatedAt,
        DashboardBlock shipmentsOverview,
        DashboardBlock catalogOverview,
        DashboardBlock reportOverview,
        DashboardBlock auditOverview,
        List<String> notices
) {
    public DashboardSummaryDto {
        if (generatedAt == null) {
            generatedAt = Instant.now();
        }
        if (notices == null) {
            notices = List.of();
        }
    }

    public DashboardSummaryDto(
            String role,
            String greeting,
            DashboardBlock shipmentsOverview,
            DashboardBlock catalogOverview,
            DashboardBlock reportOverview,
            DashboardBlock auditOverview,
            List<String> notices
    ) {
        this(role, greeting, Instant.now(), shipmentsOverview, catalogOverview, reportOverview, auditOverview, notices);
    }
}
