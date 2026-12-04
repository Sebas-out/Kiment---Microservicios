package com.kiments.salescustomers.sales.controller;
import com.kiments.salescustomers.sales.service.SaleCancellationService;
import com.kiments.salescustomers.security.BranchSecurityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/sales/{id}/cancellation")
public class SaleCancellationController {
 private final SaleCancellationService service;private final BranchSecurityService security;
 public SaleCancellationController(SaleCancellationService service,BranchSecurityService security){this.service=service;this.security=security;}
 public record Request(@NotNull UUID invoiceId,@NotBlank @Size(max=200) String reason,boolean goodsReturned,boolean notDelivered){}
 @GetMapping @PreAuthorize("hasRole('ADMIN') or hasAnyAuthority('SALE_READ','SALE_CREATE','SALE_CANCEL')")
 public SaleCancellationService.Response status(@PathVariable UUID id){return service.status(id);}
 @PostMapping @PreAuthorize("hasRole('ADMIN') or hasAuthority('SALE_CANCEL')")
 public SaleCancellationService.Response start(@PathVariable UUID id,@Valid @RequestBody Request request,@RequestHeader("Authorization") String auth){return service.start(id,request.invoiceId(),request.reason(),request.goodsReturned(),request.notDelivered(),security.getCurrentUser(),auth);}
 @PostMapping("/continue") @PreAuthorize("hasRole('ADMIN') or hasAuthority('SALE_CANCEL')")
 public SaleCancellationService.Response advance(@PathVariable UUID id,@RequestHeader("Authorization") String auth){return service.advance(id,security.getCurrentUser(),auth);}
}
