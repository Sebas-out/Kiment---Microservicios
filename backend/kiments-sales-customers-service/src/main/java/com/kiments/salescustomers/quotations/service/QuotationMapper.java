package com.kiments.salescustomers.quotations.service;

import com.kiments.salescustomers.quotations.domain.Quotation;
import com.kiments.salescustomers.quotations.dto.QuotationDtos;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.ports.catalog.CatalogClientPort;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

final class QuotationMapper {

    private QuotationMapper() {}

    record UpdatePrep(
            UUID quotationId,
            UUID originalBranchId,
            Long originalVersion,
            BigDecimal originalSubtotal,
            BigDecimal originalDiscountAmount,
            List<QuotationDtos.CreateItem> existingItems
    ) {}

    record CalculatedLine(
            CatalogClientPort.VariantSnapshot variant,
            int quantity,
            PriceType priceType,
            BigDecimal unitPrice,
            BigDecimal lineSubtotal,
            String imageUrl
    ) {}

    record CalculationResult(
            List<CalculatedLine> lines,
            BigDecimal subtotal
    ) {}

    static QuotationDtos.QuotationResponse toResponse(Quotation q) { return toResponse(q,null); }
    static QuotationDtos.QuotationResponse toResponse(Quotation q, com.kiments.salescustomers.sales.domain.Sale linked) {
        List<QuotationDtos.QuotationItemResponse> items = q.getItems().stream().map(i -> new QuotationDtos.QuotationItemResponse(
                i.getId(),
                i.getLineNumber(),
                i.getProductId(),
                i.getVariantId(),
                i.getProductNameSnapshot(),
                i.getSkuSnapshot(),
                i.getColorNameSnapshot(),
                i.getSizeNameSnapshot(),
                i.getImageUrlSnapshot(),
                i.getQuantity(),
                i.getPriceType(),
                i.getUnitPrice(),
                i.getSubtotal()
        )).toList();

        return new QuotationDtos.QuotationResponse(
                q.getId(),
                q.getQuotationNumber(),
                q.getSeriesCode(),
                q.getCustomer().getId(),
                q.getCustomerNameSnapshot(),
                q.getCustomerDocTypeSnapshot(),
                q.getCustomerDocNumSnapshot(),
                q.getCustomerPhoneSnapshot(),
                q.getCustomerEmailSnapshot(),
                q.getCustomerAddressSnapshot(),
                q.getBranchId(),
                q.getBranchNameSnapshot(),
                q.getSellerId(),
                q.getSellerNameSnapshot(),
                q.getSubtotal(),
                q.getDiscountAmount(),
                q.getTotal(),
                linked!=null&&linked.getCommercialStatus()==com.kiments.salescustomers.sales.domain.CommercialStatus.CONFIRMED?com.kiments.salescustomers.quotations.domain.QuotationStatus.CONVERTED:q.getStatus(),
                q.getObservations(),
                linked!=null?linked.getId():q.getConvertedSaleId(),
                items,
                q.getCreatedAt(),
                q.getUpdatedAt(),
                q.getVersion()
        );
    }
}
