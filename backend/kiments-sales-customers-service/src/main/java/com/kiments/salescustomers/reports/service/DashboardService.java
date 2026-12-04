package com.kiments.salescustomers.reports.service;

import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Bounded aggregate queries; never loads sale entities or paginates history in the browser. */
@Service
public class DashboardService {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private final NamedParameterJdbcTemplate jdbc;
    private final BranchSecurityService security;
    public DashboardService(NamedParameterJdbcTemplate jdbc, BranchSecurityService security) { this.jdbc=jdbc; this.security=security; }
    public record Breakdown(String label, BigDecimal value) {}
    public record Trend(String date, BigDecimal amount) {}
    public record Product(String id, String name, String variant, long quantity, BigDecimal amount) {}
    public record Totals(BigDecimal sales, BigDecimal month, BigDecimal previousMonth, long count,
                         long cancelledCount, BigDecimal cancelledAmount, long products, long variants) {}
    public record Result(Totals totals, List<Trend> sales, List<Breakdown> payments,
                         List<Breakdown> documents, List<Breakdown> statuses, List<Product> products) {}

    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Result load(UUID branchId, LocalDate from, LocalDate to) {
        LocalDate today=LocalDate.now(LIMA);
        if(from==null)from=today;if(to==null)to=today;
        if(from.isAfter(to)||to.isAfter(today)||ChronoUnit.DAYS.between(from,to)>365)
            throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_DATE_RANGE","Selecciona un rango válido de hasta 366 días, sin fechas futuras.");
        UUID branch=security.resolveBranchScope(branchId);
        if(branch==null&&!security.getCurrentUser().isAdmin())
            throw new ApiException(HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","No tienes una sucursal asignada.");
        Map<String,Object> params=new HashMap<>();
        params.put("start",Timestamp.from(from.atStartOfDay(LIMA).toInstant()));
        params.put("end",Timestamp.from(to.plusDays(1).atStartOfDay(LIMA).toInstant()));
        String scope=branch==null?"":" AND s.branch_id=:branch";
        if(branch!=null)params.put("branch",branch);
        UUID seller=security.resolveSellerScope(null);
        if(seller!=null){scope+=" AND s.seller_id=:seller";params.put("seller",seller);}
        String period=" FROM sales.sales s WHERE s.created_at>=:start AND s.created_at<:end"+scope;
        var summary=jdbc.queryForMap("SELECT COALESCE(SUM(CASE WHEN commercial_status='CONFIRMED' THEN total ELSE 0 END),0) amount, COUNT(CASE WHEN commercial_status='CONFIRMED' THEN 1 END) emitted, COUNT(CASE WHEN commercial_status='CANCELLED' THEN 1 END) cancelled, COALESCE(SUM(CASE WHEN commercial_status='CANCELLED' THEN total ELSE 0 END),0) cancelled_amount"+period,params);
        var items=jdbc.queryForMap("SELECT COALESCE(SUM(i.quantity),0) units, COUNT(DISTINCT i.variant_id) variants FROM sales.sale_items i JOIN sales.sales s ON s.id=i.sale_id WHERE s.commercial_status='CONFIRMED' AND s.created_at>=:start AND s.created_at<:end"+scope,params);
        var monthParams=new HashMap<>(params);
        monthParams.put("month",Timestamp.from(today.withDayOfMonth(1).atStartOfDay(LIMA).toInstant()));
        monthParams.put("previous",Timestamp.from(today.withDayOfMonth(1).minusMonths(1).atStartOfDay(LIMA).toInstant()));
        monthParams.put("tomorrow",Timestamp.from(today.plusDays(1).atStartOfDay(LIMA).toInstant()));
        var months=jdbc.queryForMap("SELECT COALESCE(SUM(CASE WHEN s.created_at>=:month THEN total ELSE 0 END),0) current_amount, COALESCE(SUM(CASE WHEN s.created_at<:month THEN total ELSE 0 END),0) previous_amount FROM sales.sales s WHERE s.commercial_status='CONFIRMED' AND s.created_at>=:previous AND s.created_at<:tomorrow"+scope,monthParams);
        boolean hourly=from.equals(to);
        String bucket=hourly?"EXTRACT(HOUR FROM s.created_at AT TIME ZONE 'America/Lima')":"CAST(s.created_at AT TIME ZONE 'America/Lima' AS DATE)";
        var buckets=jdbc.query("SELECT "+bucket+" bucket, SUM(total) amount"+period+" AND s.commercial_status='CONFIRMED' GROUP BY "+bucket,params,(rs,n)->new Trend(hourly?String.format("%02d:00",rs.getInt("bucket")):rs.getDate("bucket").toLocalDate().toString(),rs.getBigDecimal("amount")));
        Map<String,BigDecimal> byBucket=new HashMap<>();buckets.forEach(point->byBucket.put(point.date(),point.amount()));
        List<Trend> trend=new ArrayList<>();
        if(hourly)for(int h=0;h<24;h++){String key=String.format("%02d:00",h);trend.add(new Trend(key,byBucket.getOrDefault(key,BigDecimal.ZERO)));}
        else for(LocalDate day=from;!day.isAfter(to);day=day.plusDays(1)){String key=day.toString();trend.add(new Trend(key,byBucket.getOrDefault(key,BigDecimal.ZERO)));}
        params.put("fromDate",java.sql.Date.valueOf(from));params.put("toDate",java.sql.Date.valueOf(to));
        // Applied amount excludes cash change; operation date takes precedence over registration date.
        var payments=jdbc.query("SELECT p.payment_method_name_snapshot label, SUM(p.amount_applied) amount FROM sales.sale_payments p JOIN sales.sales s ON s.id=p.sale_id WHERE s.commercial_status='CONFIRMED' AND COALESCE(p.operation_date,CAST(p.created_at AT TIME ZONE 'America/Lima' AS DATE)) BETWEEN :fromDate AND :toDate"+scope+" GROUP BY p.payment_method_name_snapshot ORDER BY amount DESC, label",params,(rs,n)->new Breakdown(rs.getString("label"),rs.getBigDecimal("amount")));
        var documents=jdbc.query("SELECT s.document_type label,COUNT(*) amount"+period+" AND s.commercial_status='CONFIRMED' GROUP BY s.document_type ORDER BY s.document_type",params,(rs,n)->new Breakdown(rs.getString("label").replace("NOTA_DE_VENTA","Nota de venta"),rs.getBigDecimal("amount")));
        var products=jdbc.query("SELECT i.variant_id,MAX(i.product_name_snapshot) name,MAX(i.color_name_snapshot) color,MAX(i.size_name_snapshot) size,SUM(i.quantity) units,SUM(i.total) amount FROM sales.sale_items i JOIN sales.sales s ON s.id=i.sale_id WHERE s.commercial_status='CONFIRMED' AND s.created_at>=:start AND s.created_at<:end"+scope+" GROUP BY i.variant_id ORDER BY units DESC,i.variant_id LIMIT 5",params,(rs,n)->new Product(rs.getString("variant_id"),rs.getString("name"),rs.getString("color")+" / "+rs.getString("size"),rs.getLong("units"),rs.getBigDecimal("amount")));
        long count=number(summary,"emitted"),cancelled=number(summary,"cancelled");
        return new Result(new Totals(money(summary,"amount"),money(months,"current_amount"),money(months,"previous_amount"),count,cancelled,money(summary,"cancelled_amount"),number(items,"units"),number(items,"variants")),trend,payments,documents,List.of(new Breakdown("Emitida",BigDecimal.valueOf(count)),new Breakdown("Anulada",BigDecimal.valueOf(cancelled))),products);
    }
    private static long number(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
    private static BigDecimal money(Map<String,Object> row,String key){return new BigDecimal(row.get(key).toString()).setScale(2,java.math.RoundingMode.HALF_UP);}
}
