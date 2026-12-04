package com.kiments.cataloginventory.inventory.service;
import com.kiments.cataloginventory.security.BranchSecurityService;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@Service
public class ProductReportContextService {
 private final NamedParameterJdbcTemplate jdbc;private final BranchSecurityService security;
 public ProductReportContextService(NamedParameterJdbcTemplate jdbc,BranchSecurityService security){this.jdbc=jdbc;this.security=security;}
 public record Summary(long products,long variants,long outOfStock){}
 public record Category(String productId,String categoryId,String category){}
 public record Color(String name,String hex){}
 public record Context(List<Category> categories,List<Color> colors){}
 @Transactional(readOnly=true)
 public Summary summary(UUID requested){UUID branch=security.resolveBranchScope(requested);if(branch==null&&!security.getCurrentUser().isAdmin())throw new org.springframework.security.access.AccessDeniedException("Sucursal no asignada");
  Map<String,Object> params=new HashMap<>();String scope="";if(branch!=null){scope=" WHERE branch_id=:branch";params.put("branch",branch);}
  // Catalog is shared; balance aggregation ensures one row per active variant, including missing balances as zero.
  return jdbc.queryForObject("SELECT COUNT(DISTINCT p.id) products,COUNT(v.id) variants,COALESCE(SUM(CASE WHEN v.id IS NOT NULL AND COALESCE(b.quantity,0)=0 THEN 1 ELSE 0 END),0) exhausted FROM catalog_inventory.products p LEFT JOIN catalog_inventory.product_variants v ON v.product_id=p.id AND v.enabled=true LEFT JOIN (SELECT variant_id,SUM(quantity) quantity FROM catalog_inventory.stock_balances"+scope+" GROUP BY variant_id) b ON b.variant_id=v.id WHERE p.enabled=true",params,(rs,n)->new Summary(rs.getLong("products"),rs.getLong("variants"),rs.getLong("exhausted")));
 }
 @Transactional(readOnly=true)
 public Context context(List<UUID> ids,List<String> colors){
  List<Category> categories=ids.isEmpty()?List.of():jdbc.query("SELECT p.id product_id,c.id category_id,c.name category FROM catalog_inventory.products p LEFT JOIN catalog_inventory.categories c ON c.id=p.category_id WHERE p.id IN (:ids)",Map.of("ids",ids),(rs,n)->new Category(rs.getString("product_id"),rs.getString("category_id"),rs.getString("category")));
  List<Color> entries=colors.isEmpty()?List.of():jdbc.query("SELECT name,hex FROM catalog_inventory.colors WHERE name IN (:colors) ORDER BY id",Map.of("colors",colors),(rs,n)->new Color(rs.getString("name"),rs.getString("hex")));
  return new Context(categories,entries);
 }
}
