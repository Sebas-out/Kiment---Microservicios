package com.kiments.cataloginventory.inventory;
import com.kiments.cataloginventory.catalog.domain.*;import com.kiments.cataloginventory.inventory.domain.StockBalance;import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import org.junit.jupiter.api.Test;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;import org.springframework.data.domain.PageRequest;import java.math.BigDecimal;import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@DataJpaTest(properties={"spring.flyway.enabled=false","spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true","spring.jpa.properties.hibernate.default_schema=catalog_inventory"})
class InventoryExportActiveJpaTest {
 @Autowired TestEntityManager em;@Autowired StockBalanceRepository repository;
 @Test void excludesDisabledProductsAndVariantsBeforePaginationAndCount(){UUID branch=UUID.randomUUID();var category=new Category(UUID.randomUUID(),"Polos",null,true);var color=new Color(UUID.randomUUID(),"Azul","#123456",true);var size=new Size(UUID.randomUUID(),"M",1,true);em.persist(category);em.persist(color);em.persist(size);
  var active=new Product(UUID.randomUUID(),category,"Activo",null,false,false,true);var removed=new Product(UUID.randomUUID(),category,"QA eliminado",null,false,false,false);em.persist(active);em.persist(removed);
  for(int n=0;n<3;n++){var v=new ProductVariant(UUID.randomUUID(),n==1?removed:active,color,size,"SKU-"+n,"200100000000"+n,BigDecimal.TEN,null,n!=2);em.persist(v);em.persist(new StockBalance(UUID.randomUUID(),v,branch,10));}
  em.flush();em.clear();var page=repository.searchExportStockBalances(branch,null,true,PageRequest.of(0,1));assertEquals(1,page.getTotalElements());assertEquals(1,page.getContent().size());assertEquals("Activo",page.getContent().getFirst().getVariant().getProduct().getName());assertTrue(repository.searchExportStockBalances(branch,"%qa%",false,PageRequest.of(0,10)).isEmpty());assertEquals(0,repository.searchExportStockBalances(UUID.randomUUID(),null,false,PageRequest.of(0,10)).getTotalElements());
 }
}
