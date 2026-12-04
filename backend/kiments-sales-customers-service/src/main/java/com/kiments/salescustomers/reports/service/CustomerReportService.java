package com.kiments.salescustomers.reports.service;

import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;import java.sql.Timestamp;import java.time.*;import java.time.temporal.*;import java.util.*;

/** Commercial customer analytics. Generic customers never represent an identified buyer. */
@Service
public class CustomerReportService {
 private static final ZoneId LIMA=ZoneId.of("America/Lima");
 private final NamedParameterJdbcTemplate jdbc;private final BranchSecurityService security;
 public CustomerReportService(NamedParameterJdbcTemplate jdbc,BranchSecurityService security){this.jdbc=jdbc;this.security=security;}
 public record Customer(String id,String name,String document,long purchases,BigDecimal amount,long recency,String lastPurchase){}
 public record Week(LocalDate date,long newCustomers,long returningCustomers,BigDecimal returnRate){}
 public record Totals(long buyers,long newThisMonth,BigDecimal recurrence,BigDecimal amount){}
 public record Result(Totals totals,List<Customer> topPurchases,List<Customer> topAmount,List<Customer> rfm,List<Week> cohorts){}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public Result load(UUID requested,LocalDate from,LocalDate to){
  LocalDate today=LocalDate.now(LIMA);if(from==null)from=today;if(to==null)to=today;
  if(from.isAfter(to)||to.isAfter(today)||ChronoUnit.DAYS.between(from,to)>365)throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_DATE_RANGE","Selecciona un rango válido de hasta 366 días, sin fechas futuras.");
  UUID branch=security.resolveBranchScope(requested);if(branch==null&&!security.getCurrentUser().isAdmin())throw new ApiException(HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","No tienes sucursal asignada.");
  Map<String,Object> params=new HashMap<>();params.put("start",Timestamp.from(from.atStartOfDay(LIMA).toInstant()));params.put("end",Timestamp.from(to.plusDays(1).atStartOfDay(LIMA).toInstant()));params.put("month",Timestamp.from(today.withDayOfMonth(1).atStartOfDay(LIMA).toInstant()));params.put("tomorrow",Timestamp.from(today.plusDays(1).atStartOfDay(LIMA).toInstant()));
  String base=" FROM sales.sales s JOIN sales.customers c ON c.id=s.customer_id WHERE s.commercial_status='CONFIRMED' AND c.is_generic=false";
  if(branch!=null){base+=" AND s.branch_id=:branch";params.put("branch",branch);}
  final LocalDate reference=to;
  var customers=jdbc.query("SELECT s.customer_id,MAX(s.customer_name_snapshot) name,MAX(s.customer_doc_num_snapshot) document,COUNT(*) purchases,SUM(s.total) amount,MAX(s.created_at) last_purchase"+base+" AND s.created_at>=:start AND s.created_at<:end GROUP BY s.customer_id",params,(rs,n)->{
   var last=rs.getTimestamp("last_purchase").toInstant();return new Customer(rs.getString("customer_id"),rs.getString("name"),rs.getString("document"),rs.getLong("purchases"),rs.getBigDecimal("amount"),ChronoUnit.DAYS.between(last.atZone(LIMA).toLocalDate(),reference),last.toString());
  });
  Long newMonth=jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT s.customer_id"+base+" AND s.created_at<:tomorrow GROUP BY s.customer_id HAVING MIN(s.created_at)>=:month) acquired",params,Long.class);
  // Explicit Monday boundaries avoid database/session-dependent definitions of week start.
  StringBuilder bucket=new StringBuilder("CASE");int index=0;
  for(LocalDate monday=from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));!monday.isAfter(to);monday=monday.plusWeeks(1)){
   params.put("weekEnd"+index,Timestamp.from(monday.plusWeeks(1).atStartOfDay(LIMA).toInstant()));params.put("weekStart"+index,java.sql.Date.valueOf(monday));
   bucket.append(" WHEN s.created_at<:weekEnd").append(index).append(" THEN :weekStart").append(index);index++;
  }
  bucket.append(" ELSE CAST(NULL AS DATE) END");
  String firsts="SELECT s.customer_id,MIN(s.created_at) first_purchase"+base+" AND s.created_at<:end GROUP BY s.customer_id";
  var weeks=jdbc.query("WITH firsts AS ("+firsts+"), bucketed AS (SELECT "+bucket+" week_start,s.customer_id,f.first_purchase FROM sales.sales s JOIN firsts f ON f.customer_id=s.customer_id WHERE s.commercial_status='CONFIRMED' AND s.created_at>=:start AND s.created_at<:end"+(branch==null?"":" AND s.branch_id=:branch")+"), visits AS (SELECT week_start,customer_id,MIN(first_purchase) first_purchase FROM bucketed GROUP BY week_start,customer_id) SELECT week_start,COUNT(*) buyers,SUM(CASE WHEN CAST(first_purchase AT TIME ZONE 'America/Lima' AS DATE)<week_start THEN 1 ELSE 0 END) returning_customers FROM visits GROUP BY week_start ORDER BY week_start",params,(rs,n)->{long buyers=rs.getLong("buyers"),returning=rs.getLong("returning_customers");return new Week(rs.getDate("week_start").toLocalDate(),buyers-returning,returning,percent(returning,buyers));});
  Map<LocalDate,Week> byWeek=new HashMap<>();weeks.forEach(w->byWeek.put(w.date(),w));List<Week> filled=new ArrayList<>();for(LocalDate day=from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));!day.isAfter(to);day=day.plusWeeks(1))filled.add(byWeek.getOrDefault(day,new Week(day,0,0,BigDecimal.ZERO)));
  var amountOrder=Comparator.comparing(Customer::amount).reversed().thenComparing(Customer::id);var byAmount=customers.stream().sorted(amountOrder).toList();
  long recurring=customers.stream().filter(c->c.purchases()>1).count();BigDecimal total=customers.stream().map(Customer::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
  return new Result(new Totals(customers.size(),newMonth==null?0:newMonth,percent(recurring,customers.size()),total),customers.stream().sorted(Comparator.comparingLong(Customer::purchases).reversed().thenComparing(Customer::id)).limit(8).toList(),byAmount.stream().limit(6).toList(),byAmount.stream().limit(200).toList(),filled);
 }
 private static BigDecimal percent(long part,long total){return total==0?BigDecimal.ZERO:BigDecimal.valueOf(part).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(total),2,RoundingMode.HALF_UP);}
}
