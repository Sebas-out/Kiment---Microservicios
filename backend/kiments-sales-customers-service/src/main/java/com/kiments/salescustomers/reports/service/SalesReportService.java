package com.kiments.salescustomers.reports.service;

import com.kiments.salescustomers.reports.dto.ReportDtos;
import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.repository.SaleSpecifications;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.shared.MoneyUtils;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;

@Service
public class SalesReportService {

    public static final ZoneId LIMA_ZONE = ZoneId.of("America/Lima");

    private final SaleRepository saleRepository;
    private final BranchSecurityService securityService;

    public SalesReportService(SaleRepository saleRepository, BranchSecurityService securityService) {
        this.saleRepository = saleRepository;
        this.securityService = securityService;
    }

    @Transactional(readOnly = true)
    public ReportDtos.SalesSummaryResponse getSummary(UUID branchId, LocalDate fromDate, LocalDate toDate) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        DateRange range = resolveDateRange(fromDate, toDate);

        // 1. Consultar ventas emitidas en el periodo
        Specification<Sale> periodSpec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CONFIRMED, range.fromInstant(), range.toInstant()
        );
        List<Sale> periodSales = saleRepository.findAll(periodSpec);

        BigDecimal periodAmount = periodSales.stream()
                .map(Sale::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        periodAmount = MoneyUtils.scale(periodAmount);

        long emittedCount = periodSales.size();
        BigDecimal averageTicket = emittedCount > 0
                ? periodAmount.divide(BigDecimal.valueOf(emittedCount), MoneyUtils.SCALE, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // 2. Ventas del día (Hoy en America/Lima)
        LocalDate todayDate = LocalDate.now(LIMA_ZONE);
        Instant todayStart = todayDate.atStartOfDay(LIMA_ZONE).toInstant();
        Instant todayEnd = todayDate.plusDays(1).atStartOfDay(LIMA_ZONE).toInstant();

        Specification<Sale> todaySpec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CONFIRMED, todayStart, todayEnd
        );
        BigDecimal todayAmount = saleRepository.findAll(todaySpec).stream()
                .map(Sale::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        todayAmount = MoneyUtils.scale(todayAmount);

        // 3. Ventas del mes (Mes actual en America/Lima)
        LocalDate firstDayOfMonth = todayDate.withDayOfMonth(1);
        Instant monthStart = firstDayOfMonth.atStartOfDay(LIMA_ZONE).toInstant();

        Specification<Sale> monthSpec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CONFIRMED, monthStart, todayEnd
        );
        BigDecimal monthAmount = saleRepository.findAll(monthSpec).stream()
                .map(Sale::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        monthAmount = MoneyUtils.scale(monthAmount);

        // 4. Conteo de anuladas en el periodo
        Specification<Sale> cancelledSpec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CANCELLED, range.fromInstant(), range.toInstant()
        );
        long cancelledCount = saleRepository.count(cancelledSpec);

        return new ReportDtos.SalesSummaryResponse(
                todayAmount,
                monthAmount,
                periodAmount,
                averageTicket,
                emittedCount,
                cancelledCount
        );
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.DailyTrendPoint> getDailyTrend(UUID branchId, LocalDate fromDate, LocalDate toDate) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        DateRange range = resolveDateRange(fromDate, toDate);

        Specification<Sale> spec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CONFIRMED, range.fromInstant(), range.toInstant()
        );
        List<Sale> sales = saleRepository.findAll(spec);

        Map<LocalDate, List<Sale>> byDay = new HashMap<>();
        for (Sale s : sales) {
            LocalDate day = s.getCreatedAt().atZone(LIMA_ZONE).toLocalDate();
            byDay.computeIfAbsent(day, k -> new ArrayList<>()).add(s);
        }

        List<ReportDtos.DailyTrendPoint> result = new ArrayList<>();
        LocalDate cur = range.startDate();
        while (!cur.isAfter(range.endDate())) {
            List<Sale> daySales = byDay.getOrDefault(cur, Collections.emptyList());
            BigDecimal dayTotal = daySales.stream().map(Sale::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            result.add(new ReportDtos.DailyTrendPoint(cur, MoneyUtils.scale(dayTotal), daySales.size()));
            cur = cur.plusDays(1);
        }

        return result;
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.DocumentTypeDistribution> getByDocumentType(UUID branchId, LocalDate fromDate, LocalDate toDate) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        DateRange range = resolveDateRange(fromDate, toDate);

        Specification<Sale> spec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, CommercialStatus.CONFIRMED, range.fromInstant(), range.toInstant()
        );
        List<Sale> sales = saleRepository.findAll(spec);

        Map<SaleDocumentType, List<Sale>> byType = new EnumMap<>(SaleDocumentType.class);
        for (Sale s : sales) {
            byType.computeIfAbsent(s.getDocumentType(), k -> new ArrayList<>()).add(s);
        }

        List<ReportDtos.DocumentTypeDistribution> list = new ArrayList<>();
        for (SaleDocumentType type : SaleDocumentType.values()) {
            List<Sale> typeSales = byType.getOrDefault(type, Collections.emptyList());
            BigDecimal sum = typeSales.stream().map(Sale::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            String label = switch (type) {
                case NOTA_DE_VENTA -> "Nota de Venta";
                case BOLETA -> "Boleta";
                case FACTURA -> "Factura";
            };
            list.add(new ReportDtos.DocumentTypeDistribution(type.name(), label, typeSales.size(), MoneyUtils.scale(sum)));
        }
        return list;
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.StatusDistribution> getByStatus(UUID branchId, LocalDate fromDate, LocalDate toDate) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        DateRange range = resolveDateRange(fromDate, toDate);

        Specification<Sale> spec = SaleSpecifications.filterHistory(
                null, null, null, null, branchScope, null, null, range.fromInstant(), range.toInstant()
        );
        List<Sale> allSales = saleRepository.findAll(spec);

        long confirmedCount = allSales.stream().filter(s -> s.getCommercialStatus() == CommercialStatus.CONFIRMED).count();
        BigDecimal confirmedTotal = allSales.stream().filter(s -> s.getCommercialStatus() == CommercialStatus.CONFIRMED)
                .map(Sale::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);

        long cancelledCount = allSales.stream().filter(s -> s.getCommercialStatus() == CommercialStatus.CANCELLED).count();
        BigDecimal cancelledTotal = allSales.stream().filter(s -> s.getCommercialStatus() == CommercialStatus.CANCELLED)
                .map(Sale::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);

        return List.of(
                new ReportDtos.StatusDistribution("EMITIDA", "Comprobantes Emitidos", confirmedCount, MoneyUtils.scale(confirmedTotal)),
                new ReportDtos.StatusDistribution("ANULADA", "Comprobantes Anulados", cancelledCount, MoneyUtils.scale(cancelledTotal))
        );
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.BranchDistribution> getByBranch(LocalDate fromDate, LocalDate toDate) {
        DateRange range = resolveDateRange(fromDate, toDate);
        Specification<Sale> spec = SaleSpecifications.filterHistory(
                null, null, null, null, null, null, CommercialStatus.CONFIRMED, range.fromInstant(), range.toInstant()
        );
        List<Sale> sales = saleRepository.findAll(spec);

        Map<UUID, List<Sale>> byBranch = new HashMap<>();
        Map<UUID, String> branchNames = new HashMap<>();

        for (Sale s : sales) {
            byBranch.computeIfAbsent(s.getBranchId(), k -> new ArrayList<>()).add(s);
            branchNames.put(s.getBranchId(), s.getBranchNameSnapshot());
        }

        List<ReportDtos.BranchDistribution> list = new ArrayList<>();
        for (Map.Entry<UUID, List<Sale>> entry : byBranch.entrySet()) {
            BigDecimal sum = entry.getValue().stream().map(Sale::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            list.add(new ReportDtos.BranchDistribution(
                    entry.getKey(),
                    branchNames.getOrDefault(entry.getKey(), "Sucursal " + entry.getKey()),
                    entry.getValue().size(),
                    MoneyUtils.scale(sum)
            ));
        }
        list.sort(Comparator.comparing(ReportDtos.BranchDistribution::totalAmount).reversed());
        return list;
    }

    public record DateRange(LocalDate startDate, LocalDate endDate, Instant fromInstant, Instant toInstant) {}

    public DateRange resolveDateRange(LocalDate fromDate, LocalDate toDate) {
        LocalDate end = (toDate != null) ? toDate : LocalDate.now(LIMA_ZONE);
        LocalDate start = (fromDate != null) ? fromDate : end.minusDays(29);

        if (start.isAfter(end)) {
            start = end.minusDays(29);
        }

        Instant fromInstant = start.atStartOfDay(LIMA_ZONE).toInstant();
        Instant toInstant = end.plusDays(1).atStartOfDay(LIMA_ZONE).toInstant();

        return new DateRange(start, end, fromInstant, toInstant);
    }
}
