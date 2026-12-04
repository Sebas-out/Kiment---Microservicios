package com.kiments.cataloginventory.inventory;
import com.kiments.cataloginventory.inventory.service.InventoryReportServiceImpl;
import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import com.kiments.cataloginventory.inventory.domain.StockBalance;
import com.kiments.cataloginventory.catalog.repository.ProductVariantRepository;
import com.kiments.cataloginventory.catalog.domain.*;
import com.kiments.cataloginventory.security.CurrentUser;
import com.kiments.cataloginventory.shared.ExcelExportService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;import org.springframework.data.domain.*;
import java.math.BigDecimal;import java.util.*;import java.io.ByteArrayInputStream;
import static org.junit.jupiter.api.Assertions.*;import static org.mockito.Mockito.*;import static org.mockito.ArgumentMatchers.*;
class InventoryExportRegressionTest {
 private StockBalance balance(UUID branch){var category=new Category(UUID.randomUUID(),"Polos",null,true);var product=new Product(UUID.randomUUID(),category,"Polo de prueba",null,false,false,true);var variant=new ProductVariant(UUID.randomUUID(),product,new Color(UUID.randomUUID(),"Azul","#123456",true),new Size(UUID.randomUUID(),"M",1,true),"SKU-001","2001000000043",new BigDecimal("70.00"),new BigDecimal("60.00"),true);return new StockBalance(UUID.randomUUID(),variant,branch,10);}
 @Test void blankSearchExportsRealRowsInsteadOfMatchingEmptyNames()throws Exception{UUID branch=UUID.randomUUID();var repository=mock(StockBalanceRepository.class);when(repository.searchExportStockBalances(isNull(),isNull(),anyBoolean(),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(balance(branch))));var service=new InventoryReportServiceImpl(repository,mock(ProductVariantRepository.class),new ExcelExportService());var admin=new CurrentUser(UUID.randomUUID(),"ADMIN",Set.of(),null,null);for(boolean available:new boolean[]{false,true})for(String query:new String[]{null,"","   "}){byte[] bytes=service.exportStockExcel(null,query,available,admin);try(var book=new XSSFWorkbook(new ByteArrayInputStream(bytes))){var sheet=book.getSheetAt(0);assertEquals(2,sheet.getPhysicalNumberOfRows());assertEquals("Polo de prueba",sheet.getRow(1).getCell(0).getStringCellValue());assertEquals(10,sheet.getRow(1).getCell(8).getNumericCellValue());assertEquals("2001000000043",sheet.getRow(1).getCell(5).getStringCellValue());}}}
 @Test void textSearchUsesContainsPatternAndKeepsOperativeBranch()throws Exception{UUID own=UUID.randomUUID();var repository=mock(StockBalanceRepository.class);when(repository.searchExportStockBalances(eq(own),eq("%polo%"),eq(true),any(Pageable.class))).thenReturn(new PageImpl<>(List.of(balance(own))));var service=new InventoryReportServiceImpl(repository,mock(ProductVariantRepository.class),new ExcelExportService());var seller=new CurrentUser(UUID.randomUUID(),"VENTAS",Set.of(),own,null);try(var book=new XSSFWorkbook(new ByteArrayInputStream(service.exportStockExcel(null,"  POLO  ",true,seller)))){assertEquals(2,book.getSheetAt(0).getPhysicalNumberOfRows());}verify(repository).searchExportStockBalances(eq(own),eq("%polo%"),eq(true),any(Pageable.class));}
}
