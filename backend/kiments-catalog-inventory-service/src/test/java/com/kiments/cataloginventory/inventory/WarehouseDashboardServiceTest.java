package com.kiments.cataloginventory.inventory;
import com.kiments.cataloginventory.inventory.service.WarehouseDashboardService;
import com.kiments.cataloginventory.security.*;
import com.kiments.cataloginventory.exception.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class WarehouseDashboardServiceTest {
 JdbcTemplate jdbc;WarehouseDashboardService service;UUID branch=UUID.randomUUID(),foreign=UUID.randomUUID(),category=UUID.randomUUID(),product=UUID.randomUUID(),variant=UUID.randomUUID();
 @BeforeEach void setup(){
  var ds=new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=PostgreSQL;DB_CLOSE_DELAY=-1","sa","");jdbc=new JdbcTemplate(ds);
  jdbc.execute("CREATE SCHEMA catalog_inventory");
  jdbc.execute("CREATE TABLE catalog_inventory.products(id UUID,category_id UUID,name VARCHAR,enabled BOOLEAN,created_at TIMESTAMP)");
  jdbc.execute("CREATE TABLE catalog_inventory.product_variants(id UUID,product_id UUID,color_id UUID,size_id UUID,sku VARCHAR,enabled BOOLEAN)");
  jdbc.execute("CREATE TABLE catalog_inventory.stock_balances(variant_id UUID,branch_id UUID,quantity INT)");
  jdbc.execute("CREATE TABLE catalog_inventory.categories(id UUID,name VARCHAR)");
  jdbc.execute("CREATE TABLE catalog_inventory.product_images(id UUID,product_id UUID)");
  jdbc.execute("CREATE TABLE catalog_inventory.colors(id UUID,name VARCHAR)");jdbc.execute("CREATE TABLE catalog_inventory.sizes(id UUID,name VARCHAR)");
  jdbc.update("INSERT INTO catalog_inventory.categories VALUES(?,?)",category,"Polos");
  jdbc.update("INSERT INTO catalog_inventory.products VALUES(?,?,?,true,CURRENT_TIMESTAMP)",product,category,"Polo actual");
  jdbc.update("INSERT INTO catalog_inventory.product_variants VALUES(?,?,NULL,NULL,?,true)",variant,product,"SKU-1");
  var user=new CurrentUser(UUID.randomUUID(),"ALMACEN",Set.of("PRODUCT_READ","STOCK_READ"),branch,null);
  SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null));
  service=new WarehouseDashboardService(new NamedParameterJdbcTemplate(ds),new BranchSecurityService());
 }
 @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
 @Test void scopesStockWithoutDuplicatingCatalogAndIncludesUnregisteredBalances(){
  jdbc.update("INSERT INTO catalog_inventory.stock_balances VALUES(?,?,?)",variant,foreign,99);
  var missing=service.load(null);assertEquals(0,missing.metrics().units());assertEquals(1,missing.metrics().outOfStock());assertEquals(1,missing.alerts().size());assertEquals(branch,missing.alerts().getFirst().branchId());
  jdbc.update("INSERT INTO catalog_inventory.stock_balances VALUES(?,?,?)",variant,branch,2);
  jdbc.update("INSERT INTO catalog_inventory.product_images VALUES(?,?)",UUID.randomUUID(),product);
  jdbc.update("INSERT INTO catalog_inventory.product_images VALUES(?,?)",UUID.randomUUID(),product);
  var result=service.load(null);assertEquals(2,result.metrics().units());assertEquals(1,result.metrics().products());assertEquals(1,result.metrics().variants());assertEquals(1,result.metrics().lowStock());assertEquals(1,result.metrics().withPhotos());assertEquals(1,result.metrics().newProducts());assertEquals("Polos",result.categories().getFirst().label());assertEquals("Polo actual",result.recent().getFirst().name());
  jdbc.update("UPDATE catalog_inventory.products SET enabled=false WHERE id=?",product);
  var disabled=service.load(null);assertEquals(0,disabled.metrics().products());assertEquals(0,disabled.metrics().units());assertTrue(disabled.alerts().isEmpty());
 }
 @Test void rejectsForeignBranchesAndMissingAssignment(){assertThrows(ApiException.class,()->service.load(foreign));
  var user=new CurrentUser(UUID.randomUUID(),"ALMACEN",Set.of("STOCK_READ"),null,null);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null));assertThrows(org.springframework.security.access.AccessDeniedException.class,()->service.load(null));}
}
