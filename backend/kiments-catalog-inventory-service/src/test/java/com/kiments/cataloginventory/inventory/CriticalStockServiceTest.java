package com.kiments.cataloginventory.inventory;
import com.kiments.cataloginventory.inventory.service.CriticalStockService;
import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import com.kiments.cataloginventory.inventory.domain.StockBalance;
import com.kiments.cataloginventory.catalog.domain.*;
import com.kiments.cataloginventory.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import java.util.*;
import static org.mockito.Mockito.*;import static org.junit.jupiter.api.Assertions.*;
class CriticalStockServiceTest {
 @Test void restrictsQueriesToAuthorizedBranchAndBoundsEachList(){
  var repository=mock(StockBalanceRepository.class);var security=mock(BranchSecurityService.class);UUID branch=UUID.randomUUID();when(security.resolveBranchScope(null)).thenReturn(branch);
  var variant=mock(ProductVariant.class);var product=mock(Product.class);var color=mock(Color.class);var size=mock(Size.class);
  when(variant.getProduct()).thenReturn(product);when(variant.getColor()).thenReturn(color);when(variant.getSize()).thenReturn(size);when(product.getName()).thenReturn("Polo");when(color.getName()).thenReturn("Azul");when(size.getName()).thenReturn("M");
  when(repository.findCritical(branch,0,0,PageRequest.of(0,10))).thenReturn(List.of(new StockBalance(UUID.randomUUID(),variant,branch,0)));
  when(repository.findCritical(branch,1,3,PageRequest.of(0,10))).thenReturn(List.of(new StockBalance(UUID.randomUUID(),variant,branch,2)));
  var result=new CriticalStockService(repository,security).load(null);assertEquals(2,result.size());assertEquals("out",result.getFirst().level());assertEquals(2,result.get(1).available());assertTrue(result.stream().allMatch(entry->branch.equals(entry.branchId())));
 }
 @Test void unassignedUserCannotReadEveryBranch(){var repository=mock(StockBalanceRepository.class);var security=mock(BranchSecurityService.class);when(security.getCurrentUser()).thenReturn(new CurrentUser(UUID.randomUUID(),"VENTAS",Set.of("STOCK_READ"),null,null));assertThrows(org.springframework.security.access.AccessDeniedException.class,()->new CriticalStockService(repository,security).load(null));verifyNoInteractions(repository);}
}
