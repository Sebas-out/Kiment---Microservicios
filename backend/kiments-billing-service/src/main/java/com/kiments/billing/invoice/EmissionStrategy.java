package com.kiments.billing.invoice;

import com.kiments.billing.sunat.client.SunatDispatchResult;

/**
 * Estrategia de despacho fiscal según tipo de comprobante y modalidad SUNAT.
 */
public interface EmissionStrategy {

    record DispatchContext(
            Invoice invoice,
            String zipFileName,
            byte[] zipBytes,
            String billEndpointUrl,
            String solUser,
            String solPassword
    ) {}

    boolean supports(Invoice invoice);

    SunatDispatchResult dispatch(DispatchContext context);
}
