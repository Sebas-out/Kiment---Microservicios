package com.kiments.salescustomers.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

    private ReportDtos() {}

    public record SalesSummaryResponse(
            BigDecimal todayAmount,
            BigDecimal monthAmount,
            BigDecimal periodAmount,
            BigDecimal averageTicket,
            long emittedVouchersCount,
            long cancelledVouchersCount
    ) {}

    public record DailyTrendPoint(
            LocalDate date,
            BigDecimal amount,
            long count
    ) {}

    public record DocumentTypeDistribution(
            String documentType,
            String label,
            long count,
            BigDecimal totalAmount
    ) {}

    public record StatusDistribution(
            String status,
            String label,
            long count,
            BigDecimal totalAmount
    ) {}

    public record BranchDistribution(
            UUID branchId,
            String branchName,
            long count,
            BigDecimal totalAmount
    ) {}
}
