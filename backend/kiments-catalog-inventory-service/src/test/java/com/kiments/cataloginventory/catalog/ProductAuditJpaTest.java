package com.kiments.cataloginventory.catalog;
import com.kiments.cataloginventory.catalog.domain.*;
import com.kiments.cataloginventory.security.CurrentUser;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@DataJpaTest(properties={"spring.flyway.enabled=false","spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true","spring.jpa.properties.hibernate.default_schema=catalog_inventory"})
class ProductAuditJpaTest {
 @Autowired TestEntityManager em;
 @BeforeEach void reset(){SecurityContextHolder.clearContext();}
 @AfterEach void cleanup(){SecurityContextHolder.clearContext();}
 void login(UUID id){var user=new CurrentUser(id,"ADMIN",Set.of("PRODUCT_WRITE"),null,null);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user,null,List.of(new SimpleGrantedAuthority("PRODUCT_WRITE"))));}
 Product create(){var category=new Category(UUID.randomUUID(),"Auditoría",null,true);em.persist(category);var product=new Product(UUID.randomUUID(),category,"Polo",null,false,false,true);return em.persistAndFlush(product);}
 @Test void recordsRealCreatorAndEditorWithoutChangingCreatorOnUpdatesOrReads(){
  UUID creator=UUID.randomUUID(),editor=UUID.randomUUID();login(creator);var product=create();var id=product.getId();em.clear();product=em.find(Product.class,id);var created=product.getCreatedAt();var firstUpdate=product.getUpdatedAt();
  assertEquals(creator.toString(),product.getCreatedBy());assertEquals(creator.toString(),product.getUpdatedBy());
  login(editor);product.update(null,"Polo editado",null);em.flush();em.clear();product=em.find(Product.class,id);
  assertEquals(creator.toString(),product.getCreatedBy());assertEquals(editor.toString(),product.getUpdatedBy());assertEquals(created,product.getCreatedAt());assertFalse(product.getUpdatedAt().isBefore(firstUpdate));
  var editedAt=product.getUpdatedAt();login(UUID.randomUUID());em.clear();var read=em.find(Product.class,id);em.flush();assertEquals(editor.toString(),read.getUpdatedBy());assertEquals(editedAt,read.getUpdatedAt());
 }
 @Test void changingStatusOrCatalogMediaTouchesLastEditorWhileInternalWritesAreExplicit(){
  SecurityContextHolder.clearContext();var product=create();assertEquals("SYSTEM",product.getCreatedBy());
  UUID editor=UUID.randomUUID();login(editor);product.setEnabled(false);em.flush();assertEquals(editor.toString(),product.getUpdatedBy());
  product.markModified();em.flush();assertEquals("SYSTEM",product.getCreatedBy());assertEquals(editor.toString(),product.getUpdatedBy());
 }
 @Test void legacyCreatorIsPreservedAndFirstRealEditRecordsItsActor(){
  var product=create();em.getEntityManager().createNativeQuery("UPDATE catalog_inventory.products SET created_by='LEGACY_UNKNOWN', updated_by='LEGACY_UNKNOWN' WHERE id=?").setParameter(1,product.getId()).executeUpdate();em.clear();product=em.find(Product.class,product.getId());
  UUID editor=UUID.randomUUID();login(editor);product.update(null,"Actualizado",null);em.flush();assertEquals("LEGACY_UNKNOWN",product.getCreatedBy());assertEquals(editor.toString(),product.getUpdatedBy());
 }
}
