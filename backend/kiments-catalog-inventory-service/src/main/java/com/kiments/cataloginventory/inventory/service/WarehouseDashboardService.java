package com.kiments.cataloginventory.inventory.service;
import com.kiments.cataloginventory.security.BranchSecurityService;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;
@Service
public class WarehouseDashboardService {
 private final NamedParameterJdbcTemplate jdbc;private final BranchSecurityService security;
 public WarehouseDashboardService(NamedParameterJdbcTemplate jdbc,BranchSecurityService security){this.jdbc=jdbc;this.security=security;}
 public record Metrics(long products,long variants,long units,long outOfStock,long lowStock,long withPhotos,long newProducts,long categories){}
 public record Category(String label,long value){}
 public record Recent(String id,String name,String category,String createdAt){}
 public record Result(Metrics metrics,List<Category> categories,List<Recent> recent,List<CriticalStockService.Entry> alerts){}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public Result load(UUID requested){
  UUID branch=security.resolveBranchScope(requested);
  if(branch==null&&!security.getCurrentUser().isAdmin())throw new org.springframework.security.access.AccessDeniedException("Sucursal no asignada");
  Map<String,Object> params=new HashMap<>();if(branch!=null)params.put("branch",branch);
  params.put("week",Timestamp.from(LocalDate.now(ZoneId.of("America/Lima")).minusDays(6).atStartOfDay(ZoneId.of("America/Lima")).toInstant()));
  var catalog=jdbc.queryForMap("SELECT COUNT(*) products,COUNT(DISTINCT p.category_id) categories,COALESCE(SUM(CASE WHEN p.created_at>=:week THEN 1 ELSE 0 END),0) recent,COALESCE(SUM(CASE WHEN EXISTS(SELECT 1 FROM catalog_inventory.product_images i WHERE i.product_id=p.id) THEN 1 ELSE 0 END),0) photos FROM catalog_inventory.products p WHERE p.enabled=true",params);
  String base=" FROM catalog_inventory.product_variants v JOIN catalog_inventory.products p ON p.id=v.product_id LEFT JOIN (SELECT variant_id,SUM(quantity) quantity FROM catalog_inventory.stock_balances"+(branch==null?"":" WHERE branch_id=:branch")+" GROUP BY variant_id) b ON b.variant_id=v.id LEFT JOIN catalog_inventory.colors c ON c.id=v.color_id LEFT JOIN catalog_inventory.sizes z ON z.id=v.size_id WHERE p.enabled=true AND v.enabled=true";
  var stock=jdbc.queryForMap("SELECT COUNT(*) variants,COALESCE(SUM(COALESCE(b.quantity,0)),0) units,COALESCE(SUM(CASE WHEN COALESCE(b.quantity,0)<=0 THEN 1 ELSE 0 END),0) exhausted,COALESCE(SUM(CASE WHEN b.quantity BETWEEN 1 AND 3 THEN 1 ELSE 0 END),0) low"+base,params);
  var categories=jdbc.query("SELECT COALESCE(c.name,'Sin categoría') label,COUNT(*) amount FROM catalog_inventory.products p LEFT JOIN catalog_inventory.categories c ON c.id=p.category_id WHERE p.enabled=true GROUP BY c.id,c.name ORDER BY amount DESC,label LIMIT 8",params,(r,n)->new Category(r.getString("label"),r.getLong("amount")));
  var recent=jdbc.query("SELECT p.id,p.name,c.name category,p.created_at FROM catalog_inventory.products p LEFT JOIN catalog_inventory.categories c ON c.id=p.category_id WHERE p.enabled=true ORDER BY p.created_at DESC,p.id LIMIT 6",params,(r,n)->new Recent(r.getString("id"),r.getString("name"),r.getString("category"),r.getTimestamp("created_at").toInstant().toString()));
  List<CriticalStockService.Entry> alerts=new ArrayList<>();
  for(boolean empty:new boolean[]{true,false})alerts.addAll(jdbc.query("SELECT v.id,p.name,c.name color,z.name size,v.sku,COALESCE(b.quantity,0) available"+base+(empty?" AND COALESCE(b.quantity,0)<=0":" AND b.quantity BETWEEN 1 AND 3")+" ORDER BY available,p.name,v.id LIMIT 10",params,(r,n)->new CriticalStockService.Entry(r.getString("id"),r.getString("name"),Objects.toString(r.getString("color"),"Sin color")+" / "+Objects.toString(r.getString("size"),"Sin talla"),r.getString("sku"),branch,r.getInt("available"),empty?"out":"low")));
  return new Result(new Metrics(num(catalog,"products"),num(stock,"variants"),num(stock,"units"),num(stock,"exhausted"),num(stock,"low"),num(catalog,"photos"),num(catalog,"recent"),num(catalog,"categories")),categories,recent,alerts);
 }
 private long num(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
}
