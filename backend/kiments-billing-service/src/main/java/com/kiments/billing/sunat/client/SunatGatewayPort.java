package com.kiments.billing.sunat.client;

public interface SunatGatewayPort {

    record DispatchRequest(
            String zipFileName,
            byte[] zipBytes,
            String endpointUrl,
            String ruc,
            String solUser,
            String solPassword
    ) {}

    record CdrQueryRequest(
            String ruc,
            String docTypeCode,
            String seriesCode,
            long correlativeNumber,
            String consultEndpointUrl,
            String solUser,
            String solPassword
    ) {}

    SunatDispatchResult sendBill(DispatchRequest request);

    SunatDispatchResult sendSummary(DispatchRequest request);

    SunatDispatchResult getStatus(String ticket, String endpointUrl, String ruc, String solUser, String solPassword);

    SunatDispatchResult getStatusCdr(CdrQueryRequest request);

    boolean checkWsdlReachability(String billEndpointUrl);
}
