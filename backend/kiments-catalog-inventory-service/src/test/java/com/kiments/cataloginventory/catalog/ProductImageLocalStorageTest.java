package com.kiments.cataloginventory.catalog;
import com.kiments.cataloginventory.catalog.domain.*;
import com.kiments.cataloginventory.catalog.repository.*;
import com.kiments.cataloginventory.catalog.service.ProductImageServiceImpl;
import com.kiments.cataloginventory.config.StorageProperties;
import com.kiments.cataloginventory.ports.storage.LocalStorageAdapter;
import com.kiments.cataloginventory.exception.ApiException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.*;
import org.springframework.mock.web.MockMultipartFile;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@DataJpaTest(properties={"spring.flyway.enabled=false","spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.properties.hibernate.hbm2ddl.create_namespaces=true","spring.jpa.properties.hibernate.default_schema=catalog_inventory"})
class ProductImageLocalStorageTest {
 @Autowired TestEntityManager em;
 @Autowired ProductRepository products;
 @Autowired ColorRepository colors;
 @Autowired ProductImageRepository images;
 @TempDir Path folder;
 @Test void uploadReadAndReplacePersistOnlyTheActiveGlobalPhoto() throws Exception {
  var properties=new StorageProperties();properties.getLocal().setBaseDir(folder.toString());
  var storage=new LocalStorageAdapter(properties);var service=new ProductImageServiceImpl(products,colors,images,storage);
  var category=new Category(UUID.randomUUID(),"Fotos de prueba",null,true);em.persist(category);
  var product=new Product(UUID.randomUUID(),category,"Producto de prueba",null,false,false,true);em.persistAndFlush(product);
  byte[] png=picture("png");var first=service.uploadImage(product.getId(),null,new MockMultipartFile("file","foto.png","image/png",png));em.flush();
  var original=images.findById(first.id()).orElseThrow();String oldKey=original.getStorageKey();
  assertTrue(Files.exists(folder.resolve(oldKey)));assertEquals(32,ImageIO.read(new java.io.ByteArrayInputStream(service.getImageBytes(product.getId(),first.id()))).getWidth());
  var second=service.uploadImage(product.getId(),null,new MockMultipartFile("file","foto.jpg","image/jpeg",picture("jpeg")));em.flush();
  assertFalse(Files.exists(folder.resolve(oldKey)));assertEquals("image/jpeg",second.mimeType());
  var saved=images.findById(second.id()).orElseThrow();assertTrue(saved.getStorageKey().endsWith(".jpg"));
  var reopened=new LocalStorageAdapter(properties);assertArrayEquals(service.getImageBytes(product.getId(),second.id()),reopened.retrieveImage(saved.getStorageKey()));
  try(var files=Files.list(folder)){assertEquals(1,files.count());}
  assertThrows(ApiException.class,()->service.uploadImage(product.getId(),null,new MockMultipartFile("file","fake.png","image/png","not an image".getBytes())));
 }
 private byte[] picture(String format) throws Exception {var image=new BufferedImage(32,24,BufferedImage.TYPE_INT_RGB);var out=new ByteArrayOutputStream();assertTrue(ImageIO.write(image,format,out));return out.toByteArray();}
}
