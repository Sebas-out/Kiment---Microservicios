package com.kiments.billing.invoice;

import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.PageResponse;
import com.kiments.billing.crypto.StorageService;
import com.kiments.billing.document.FiscalPdfService;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

@Service
public class InvoiceQueryService {

    private final InvoiceRepository invoiceRepository;
    private final BranchSecurityService branchSecurity;
    private final StorageService storageService;
    private final FiscalPdfService pdfService;
    private final InvoiceMapper mapper;

    public InvoiceQueryService(InvoiceRepository invoiceRepository,
                               BranchSecurityService branchSecurity,
                               StorageService storageService,
                               FiscalPdfService pdfService,
                               InvoiceMapper mapper) {
        this.invoiceRepository = invoiceRepository;
        this.branchSecurity = branchSecurity;
        this.storageService = storageService;
        this.pdfService = pdfService;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceDtos.InvoiceResponse> list(
            UUID branchId,
            InvoiceType documentType,
            InvoiceStatus status,
            SunatEnvironment environment,
            UUID saleId,
            String seriesCode,
            String query,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size
    ) {
        return listScoped(branchId,documentType,status,environment,saleId,seriesCode,query,fromDate,toDate,page,size,null);
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceDtos.InvoiceResponse> listScoped(UUID branchId, InvoiceType documentType,
            InvoiceStatus status, SunatEnvironment environment, UUID saleId, String seriesCode, String query,
            LocalDate fromDate, LocalDate toDate, int page, int size, java.util.Set<UUID> ownedSales) {
        UUID scopedBranch = branchSecurity.resolveBranchScope(branchId);
        int validatedPage = Math.max(0, page);
        int validatedSize = Math.clamp(size, 1, 100);
        Pageable pageable = PageRequest.of(
                validatedPage,
                validatedSize,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))
        );

        Specification<Invoice> spec = InvoiceSpecifications.filter(
                scopedBranch, documentType, status, environment, saleId, seriesCode, query, fromDate, toDate);
        if (ownedSales != null) spec=spec.and((root,q,cb)->ownedSales.isEmpty()?cb.disjunction():root.get("saleId").in(ownedSales));
        Page<Invoice> resultPage = invoiceRepository.findAll(spec, pageable);
        return PageResponse.from(resultPage.map(inv -> {
            inv.getLines().size();
            inv.getInstallments().size();
            return mapper.toResponse(inv);
        }));
    }

    /** Commercial filters are resolved over HTTP before entering this local transaction. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceDtos.InvoiceResponse> register(InvoiceRegisterService.Filter f,
            java.util.Set<UUID> saleIds, int page, int size) {
        UUID branch = branchSecurity.resolveBranchScope(f.branchId());
        Specification<Invoice> spec = InvoiceSpecifications.filter(branch, f.documentType(), null,
                f.environment(), null, null, f.query(), f.fromDate(), f.toDate());
        if (saleIds != null) spec = spec.and((root, q, cb) -> saleIds.isEmpty()
                ? cb.disjunction() : root.get("saleId").in(saleIds));
        if (f.statusGroup() != null && !f.statusGroup().isBlank()) {
            var statuses = InvoiceRegisterService.statuses(f.statusGroup());
            spec = spec.and((root, q, cb) -> root.get("status").in(statuses));
        }
        return PageResponse.from(invoiceRepository.findAll(spec,
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100),
                        Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))))
                .map(inv -> { inv.getLines().size(); inv.getInstallments().size(); return mapper.toResponse(inv); }));
    }

    @Transactional(readOnly = true)
    public InvoiceDtos.InvoiceResponse getById(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        return mapper.toResponse(inv);
    }

    @Transactional(readOnly = true)
    public InvoiceDtos.InvoiceStatusResponse getStatus(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        return mapper.toStatusResponse(inv);
    }

    public record ArtifactContent(String fileName, byte[] bytes) {}

    @Transactional(readOnly = true)
    public ArtifactContent getXml(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        if (inv.getXmlStorageKey() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "XML_NOT_AVAILABLE",
                    "El XML del comprobante aún no ha sido generado");
        }
        String fileName = inv.getIssuerRuc() + "-" + inv.getSunatDocTypeCode() + "-" + inv.getFullDocumentNumber() + ".xml";
        return new ArtifactContent(fileName, storageService.read(inv.getXmlStorageKey()));
    }

    @Transactional(readOnly = true)
    public ArtifactContent getCdr(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        if (inv.getCdrStorageKey() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CDR_NOT_AVAILABLE",
                    "El comprobante no posee CDR oficial de SUNAT (estado actual: " + inv.getStatus()
                            + ", modo: " + inv.getIntegrationMode() + ")");
        }
        String fileName = "R-" + inv.getIssuerRuc() + "-" + inv.getSunatDocTypeCode() + "-" + inv.getFullDocumentNumber() + ".zip";
        return new ArtifactContent(fileName, storageService.read(inv.getCdrStorageKey()));
    }

    @Transactional(readOnly = true)
    public ArtifactContent getPdfA4(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        return new ArtifactContent(inv.getFullDocumentNumber() + ".pdf", pdfService.renderA4(inv));
    }

    @Transactional(readOnly = true)
    public ArtifactContent getTicket80(UUID id) {
        Invoice inv = requireAccessibleInvoice(id);
        return new ArtifactContent("ticket-" + inv.getFullDocumentNumber() + ".pdf", pdfService.renderTicket80mm(inv));
    }

    private Invoice requireAccessibleInvoice(UUID id) {
        Invoice inv = invoiceRepository.findDetailedById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Comprobante no encontrado"));
        branchSecurity.enforceBranchAccess(inv.getBranchId());
        return inv;
    }
}
