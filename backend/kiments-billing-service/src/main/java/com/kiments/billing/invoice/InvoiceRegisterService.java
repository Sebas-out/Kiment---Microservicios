package com.kiments.billing.invoice;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiments.billing.common.ApiException;
import com.kiments.billing.common.PageResponse;
import com.kiments.billing.security.BranchSecurityService;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;

@Service
public class InvoiceRegisterService {
    public record Filter(UUID branchId, InvoiceType documentType, String statusGroup, SunatEnvironment environment,
            UUID customerId, UUID sellerId, String query, LocalDate fromDate, LocalDate toDate) {
        public Filter {
            LocalDate today = LocalDate.now(ZoneId.of("America/Lima"));
            if (fromDate == null) fromDate = toDate == null ? today : toDate;
            if (toDate == null) toDate = fromDate;
            if (fromDate.isAfter(toDate)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "El rango de fechas no es válido.");
            statuses(statusGroup);
        }
    }
    public static Set<InvoiceStatus> statuses(String group) {
        if (group == null || group.isBlank()) return Set.of();
        return switch (group) {
            case "PENDING" -> EnumSet.of(InvoiceStatus.PENDING, InvoiceStatus.PROCESSING, InvoiceStatus.SENT_PENDING_TICKET, InvoiceStatus.UNKNOWN, InvoiceStatus.VOID_PENDING);
            case "ACCEPTED" -> EnumSet.of(InvoiceStatus.ACCEPTED, InvoiceStatus.ACCEPTED_WITH_OBSERVATIONS);
            case "REJECTED" -> EnumSet.of(InvoiceStatus.REJECTED);
            case "VOID_PENDING" -> EnumSet.of(InvoiceStatus.VOID_PENDING);
            case "VOIDED" -> EnumSet.of(InvoiceStatus.VOIDED);
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS_GROUP", "Estado de comprobante no válido.");
        };
    }
    private final InvoiceQueryService queries;
    private final InvoiceSalesDirectory sales;
    private final BranchSecurityService security;
    private final ObjectMapper mapper;
    public InvoiceRegisterService(InvoiceQueryService queries, InvoiceSalesDirectory sales, BranchSecurityService security, ObjectMapper mapper) {
        this.queries=queries; this.sales=sales; this.security=security; this.mapper=mapper;
    }
    /** Request-local cache only. No token or customer data survives the request. */
    public class Session {
        private final Filter filter;
        private final String authorization;
        private final Map<UUID,JsonNode> cache = new HashMap<>();
        private final Set<UUID> matching;
        private boolean metadataFailed;
        private Session(Filter filter, String authorization) {
            this.filter=filter; this.authorization=authorization;
            UUID branch=security.resolveBranchScope(filter.branchId());
            UUID seller=security.getCurrentUser().isAdmin() || security.getCurrentUser().serviceAccount()?filter.sellerId():security.getCurrentUser().userId();
            if (filter.customerId()!=null || seller!=null) {
                cache.putAll(sales.matching(filter.customerId(), seller, branch, authorization));
                matching=new HashSet<>(cache.keySet());
            } else matching=null;
        }
        public PageResponse<Map<String,Object>> page(int page,int size, boolean strict) {
            var data=queries.register(filter, matching, page,size);
            if (strict && data.totalElements()>InvoiceExcelService.MAX_INVOICES) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"EXPORT_TOO_LARGE", "El reporte supera 1000 comprobantes. Reduce el periodo o selecciona más filtros.");
            var rows=new ArrayList<Map<String,Object>>();
            for (var invoice:data.content()) {
                Map<String,Object> row=mapper.convertValue(invoice,new TypeReference<LinkedHashMap<String,Object>>(){});
                JsonNode sale=cache.get(invoice.saleId());
                try {
                    if(sale==null) { if(metadataFailed) throw InvoiceSalesDirectory.unavailable(); sale=sales.get("/api/v1/sales/"+invoice.saleId(), authorization); cache.put(invoice.saleId(),sale); }
                    for(String key:List.of("orderSequence","orderNumber","sellerId","sellerName","customerId","customerPhone","branchName"))
                        row.put(key,mapper.convertValue(sale.path(key),Object.class));
                    row.put("paymentCount",sale.path("payments").size());
                    row.put("saleItems",mapper.convertValue(sale.path("items"),Object.class));
                } catch(ApiException e) {
                    if(strict) throw e;
                    metadataFailed=true;
                    row.put("metadataUnavailable",true);
                }
                rows.add(row);
            }
            return new PageResponse<>(rows,data.page(),data.size(),data.totalElements(),data.totalPages(),data.last());
        }
    }
    public Session open(Filter filter,String authorization) { return new Session(filter,authorization); }
}
