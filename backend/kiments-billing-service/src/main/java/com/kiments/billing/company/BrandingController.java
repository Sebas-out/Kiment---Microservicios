package com.kiments.billing.company;

import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;

/** Non-sensitive company identity for authenticated POS users. No SUNAT secrets or storage paths. */
@RestController @RequestMapping("/api/v1/branding") @PreAuthorize("isAuthenticated()")
public class BrandingController {
 public record Branding(String name,String businessName,String ruc,boolean hasLogo,String logoVersion,String address,String phone,String email){}
 private final CompanyService service;
 public BrandingController(CompanyService service){this.service=service;}
 @GetMapping @Transactional(readOnly=true)
 public Branding get(){var company=service.requirePrimaryEntity();String name=company.getTradeName()!=null&&!company.getTradeName().isBlank()?company.getTradeName():company.getBusinessName();return new Branding(name,company.getBusinessName(),company.getRuc(),company.getLogoStorageKey()!=null,company.getLogoChecksumSha256()!=null?company.getLogoChecksumSha256():Long.toString(company.getVersion()),company.getFiscalAddress(),company.getPhone(),company.getEmail());}
 @GetMapping("/logo")
 public ResponseEntity<byte[]> logo(){var logo=service.getLogoContent();return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(logo.contentType())).body(logo.bytes());}
}
