package com.kiments.salescustomers.sales.controller;
import com.kiments.salescustomers.sales.service.FiscalConversionService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
@RestController
public class FiscalConversionController {
 private final FiscalConversionService service;
 public FiscalConversionController(FiscalConversionService service){this.service=service;}
 @GetMapping("/api/v1/sales/{id}/fiscal-status")
 @PreAuthorize("hasAnyAuthority('SALE_READ','SALE_CREATE') and hasAuthority('INVOICE_READ')")
 public JsonNode status(@PathVariable UUID id,@RequestHeader("Authorization") String auth){return service.status(id,auth);}
 @PostMapping("/api/v1/internal/sales/{id}/fiscal-status")
 @PreAuthorize("hasAuthority('BILLING_CALLBACK')")
 public void callback(@PathVariable UUID id,@RequestHeader("X-Service-Token") String token){service.status(id,"Service "+token,true);}
 public record Request(@NotBlank String documentType,@NotNull UUID customerId){}
 @PostMapping("/api/v1/sales/{id}/convert-fiscal")
 @PreAuthorize("hasAuthority('SALE_CREATE') and hasAuthority('INVOICE_CREATE')")
 public JsonNode convert(@PathVariable UUID id,@Valid @RequestBody Request request,@RequestHeader("Authorization") String authorization){return service.convert(id,request.documentType(),request.customerId(),authorization);}
}
