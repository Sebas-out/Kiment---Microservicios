package com.kiments.billing.invoice;

import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoices")
@PreAuthorize("hasRole('ADMIN') or hasAuthority('INVOICE_READ')")
public class InvoiceRegisterController {
    private final InvoiceRegisterService register;
    private final InvoiceExcelService excel;
    public InvoiceRegisterController(InvoiceRegisterService register,InvoiceExcelService excel) {this.register=register;this.excel=excel;}
    @GetMapping({"/register","/excel"})
    public ResponseEntity<?> list(
            @RequestHeader(value="Authorization",required=false) String authorization,
            @RequestParam(required=false) UUID branchId,
            @RequestParam(required=false) InvoiceType documentType,
            @RequestParam(required=false) String statusGroup,
            @RequestParam(required=false) SunatEnvironment environment,
            @RequestParam(required=false) UUID customerId,
            @RequestParam(required=false) UUID sellerId,
            @RequestParam(required=false) String query,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required=false) @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="10") int size,
            jakarta.servlet.http.HttpServletRequest request) {
        var filter=new InvoiceRegisterService.Filter(branchId,documentType,statusGroup,environment,customerId,sellerId,query,fromDate,toDate);
        var session=register.open(filter,authorization);
        if(request.getRequestURI().endsWith("/excel")) return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename("comprobantes_"+filter.fromDate()+"_"+filter.toDate()+".xlsx").build().toString())
                .body(excel.export(session));
        return ResponseEntity.ok(session.page(page,size,false));
    }
}
