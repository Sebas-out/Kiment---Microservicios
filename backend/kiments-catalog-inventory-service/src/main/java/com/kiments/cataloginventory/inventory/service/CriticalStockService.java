package com.kiments.cataloginventory.inventory.service;
import com.kiments.cataloginventory.inventory.repository.StockBalanceRepository;
import com.kiments.cataloginventory.security.BranchSecurityService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.PageRequest;
import java.util.*;
@Service
public class CriticalStockService {
 public record Entry(String id,String name,String variant,String sku,UUID branchId,int available,String level){}
 private final StockBalanceRepository repository;private final BranchSecurityService security;
 public CriticalStockService(StockBalanceRepository repository,BranchSecurityService security){this.repository=repository;this.security=security;}
 @Transactional(readOnly=true)
 public List<Entry> load(UUID requested){UUID branch=security.resolveBranchScope(requested);
  if(branch==null&&!security.getCurrentUser().isAdmin())throw new org.springframework.security.access.AccessDeniedException("Sucursal no asignada");
  List<Entry> result=new ArrayList<>();
  for(int min:new int[]{0,1})for(var balance:repository.findCritical(branch,min,min==0?0:3,PageRequest.of(0,10))){var v=balance.getVariant();result.add(new Entry(balance.getId().toString(),v.getProduct().getName(),v.getColor().getName()+" / "+v.getSize().getName(),v.getSku(),balance.getBranchId(),balance.getQuantity(),min==0?"out":"low"));}
  return result;
 }
}
