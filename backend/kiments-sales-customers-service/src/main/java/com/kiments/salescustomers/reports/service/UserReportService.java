package com.kiments.salescustomers.reports.service;

import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.ToDoubleFunction;

/** Read-only commercial performance, grouped by immutable seller ID, never by display name. */
@Service
public class UserReportService {
    private static final ZoneId LIMA=ZoneId.of("America/Lima");
    private final NamedParameterJdbcTemplate jdbc;
    private final BranchSecurityService security;
    public UserReportService(NamedParameterJdbcTemplate jdbc,BranchSecurityService security){this.jdbc=jdbc;this.security=security;}
    public record User(UUID sellerId,String sellerName,BigDecimal amount,long sales,BigDecimal average,long cancellations,BigDecimal cancelledAmount){}
    public record Day(LocalDate date,UUID sellerId,BigDecimal amount,long sales,long cancellations,BigDecimal cancelledAmount){}
    public record Result(LocalDate from,LocalDate to,List<User> users,List<Day> daily){}
    private static final String METRICS="COALESCE(SUM(CASE WHEN commercial_status='CONFIRMED' THEN total ELSE 0 END),0) amount, COUNT(CASE WHEN commercial_status='CONFIRMED' THEN 1 END) sales, COUNT(CASE WHEN commercial_status='CANCELLED' THEN 1 END) cancellations, COALESCE(SUM(CASE WHEN commercial_status='CANCELLED' THEN total ELSE 0 END),0) cancelled_amount";

    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Result load(UUID requestedBranch,LocalDate from,LocalDate to){
        LocalDate today=LocalDate.now(LIMA);if(from==null)from=today;if(to==null)to=today;
        if(from.isAfter(to)||to.isAfter(today)||ChronoUnit.DAYS.between(from,to)>365)
            throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_DATE_RANGE","Selecciona un rango válido de hasta 366 días, sin fechas futuras.");
        UUID branch=security.resolveBranchScope(requestedBranch);
        if(branch==null&&!security.getCurrentUser().isAdmin())throw new ApiException(HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","No tienes una sucursal asignada.");
        Map<String,Object> params=new HashMap<>();params.put("start",Timestamp.from(from.atStartOfDay(LIMA).toInstant()));params.put("end",Timestamp.from(to.plusDays(1).atStartOfDay(LIMA).toInstant()));
        String where=" FROM sales.sales WHERE created_at>=:start AND created_at<:end AND commercial_status IN ('CONFIRMED','CANCELLED')";
        if(branch!=null){where+=" AND branch_id=:branch";params.put("branch",branch);}
        List<User> users=jdbc.query("SELECT seller_id,MAX(seller_name_snapshot) seller_name,"+METRICS+where+" GROUP BY seller_id ORDER BY amount DESC,seller_id",params,(rs,n)->{
            long count=rs.getLong("sales");BigDecimal amount=rs.getBigDecimal("amount");return new User(rs.getObject("seller_id",UUID.class),rs.getString("seller_name"),amount,count,count==0?BigDecimal.ZERO:amount.divide(BigDecimal.valueOf(count),2,RoundingMode.HALF_UP),rs.getLong("cancellations"),rs.getBigDecimal("cancelled_amount"));
        });
        // Only the five leaders of each trend metric need daily series (at most twenty sellers).
        Set<UUID> leaders=new LinkedHashSet<>();
        List<ToDoubleFunction<User>> metrics=List.of(u->u.amount().doubleValue(),u->u.sales(),u->u.cancellations(),u->u.cancelledAmount().doubleValue());
        for(var metric:metrics)users.stream().sorted(Comparator.comparingDouble(metric).reversed().thenComparing(u->u.sellerId().toString())).limit(5).forEach(u->leaders.add(u.sellerId()));
        List<Day> daily=List.of();
        if(!leaders.isEmpty()){
            params.put("leaders",leaders);String date="CAST(created_at AT TIME ZONE 'America/Lima' AS DATE)";
            daily=jdbc.query("SELECT "+date+" report_day,seller_id,"+METRICS+where+" AND seller_id IN (:leaders) GROUP BY "+date+",seller_id ORDER BY "+date+",seller_id",params,(rs,n)->new Day(rs.getDate("report_day").toLocalDate(),rs.getObject("seller_id",UUID.class),rs.getBigDecimal("amount"),rs.getLong("sales"),rs.getLong("cancellations"),rs.getBigDecimal("cancelled_amount")));
        }
        return new Result(from,to,users,daily);
    }
}
