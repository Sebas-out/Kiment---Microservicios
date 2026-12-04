package com.kiments.salescustomers.reports.service;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;import java.sql.Timestamp;import java.time.*;import java.time.temporal.ChronoUnit;import java.util.*;
@Service
public class ProductReportService {
 private final NamedParameterJdbcTemplate jdbc;private final BranchSecurityService security;
 public ProductReportService(NamedParameterJdbcTemplate jdbc,BranchSecurityService security){this.jdbc=jdbc;this.security=security;}
 public record Variant(String id,String productId,String name,String color,String size,String sku,long units,BigDecimal amount){}
 public record Product(String productId,BigDecimal amount){}
 public record Cell(String color,String size,long units,BigDecimal amount){}
 public record Result(long units,BigDecimal amount,List<Variant> topUnits,List<Variant> topAmount,List<Product> byProduct,List<Cell> heatmap){}
 private record Dimensions(String color,String size){}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public Result load(UUID requested,LocalDate from,LocalDate to){
  var zone=ZoneId.of("America/Lima");var today=LocalDate.now(zone);if(from==null)from=today;if(to==null)to=today;
  if(from.isAfter(to)||to.isAfter(today)||ChronoUnit.DAYS.between(from,to)>365)throw new ApiException(HttpStatus.BAD_REQUEST,"INVALID_DATE_RANGE","Selecciona un rango válido de hasta 366 días, sin fechas futuras.");
  UUID branch=security.resolveBranchScope(requested);if(branch==null&&!security.getCurrentUser().isAdmin())throw new ApiException(HttpStatus.FORBIDDEN,"BRANCH_ACCESS_DENIED","No tienes sucursal asignada.");
  Map<String,Object> params=new HashMap<>();params.put("start",Timestamp.from(from.atStartOfDay(zone).toInstant()));params.put("end",Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant()));
  String scope=branch==null?"":" AND s.branch_id=:branch";if(branch!=null)params.put("branch",branch);
  var rows=jdbc.query("SELECT i.variant_id,i.product_id,MAX(i.product_name_snapshot) name,MAX(i.color_name_snapshot) color,MAX(i.size_name_snapshot) size,MAX(i.sku_snapshot) sku,SUM(i.quantity) units,SUM(i.total) amount FROM sales.sale_items i JOIN sales.sales s ON s.id=i.sale_id WHERE s.commercial_status='CONFIRMED' AND s.created_at>=:start AND s.created_at<:end"+scope+" GROUP BY i.variant_id,i.product_id",params,(rs,n)->new Variant(rs.getString("variant_id"),rs.getString("product_id"),rs.getString("name"),rs.getString("color"),rs.getString("size"),rs.getString("sku"),rs.getLong("units"),rs.getBigDecimal("amount")));
  Map<String,BigDecimal> products=new TreeMap<>();Map<Dimensions,Cell> cells=new LinkedHashMap<>();long units=0;BigDecimal amount=BigDecimal.ZERO;
  for(var row:rows){units+=row.units();amount=amount.add(row.amount());products.merge(row.productId(),row.amount(),BigDecimal::add);var key=new Dimensions(row.color(),row.size());var old=cells.getOrDefault(key,new Cell(row.color(),row.size(),0,BigDecimal.ZERO));cells.put(key,new Cell(row.color(),row.size(),old.units()+row.units(),old.amount().add(row.amount())));}
  var topUnits=rows.stream().sorted(Comparator.comparingLong(Variant::units).reversed().thenComparing(Variant::id)).limit(8).toList();
  var topAmount=rows.stream().sorted(Comparator.comparing(Variant::amount).reversed().thenComparing(Variant::id)).limit(8).toList();
  return new Result(units,amount,topUnits,topAmount,products.entrySet().stream().map(e->new Product(e.getKey(),e.getValue())).toList(),cells.values().stream().sorted(Comparator.comparing(Cell::color).thenComparing(Cell::size)).toList());
 }
}
