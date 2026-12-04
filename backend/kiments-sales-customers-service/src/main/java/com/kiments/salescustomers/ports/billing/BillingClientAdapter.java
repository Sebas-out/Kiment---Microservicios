package com.kiments.salescustomers.ports.billing;

import com.kiments.salescustomers.config.BillingClientProperties;
import com.kiments.salescustomers.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BillingClientAdapter implements BillingClientPort {

    private static final Logger log = LoggerFactory.getLogger(BillingClientAdapter.class);

    private final BillingClientProperties properties;

    public BillingClientAdapter(BillingClientProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isAvailable() {
        return properties.isEnabled();
    }

    @Override
    public BillingEmissionResponse emitDocument(BillingEmissionRequest request, String idempotencyKey, String bearerToken) {
        if (!properties.isEnabled()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BILLING_SERVICE_UNAVAILABLE",
                    "El servicio de Facturación Electrónica (MS-04) no está activo ni disponible en el entorno actual. " +
                    "No es posible emitir comprobantes fiscales (" + request.documentType() + ") de forma simulada. " +
                    "Utilice el comprobante comercial interno NOTA_DE_VENTA para continuar con la venta.");
        }

        // Cuando MS-04 esté disponible, se invocará el endpoint REST de Facturación
        log.info("Invocando servicio de Facturación en {} para saleId {}", properties.getBaseUri(), request.saleId());
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BILLING_SERVICE_UNAVAILABLE",
                "Integración con MS-04 pendiente de despliegue en servidor.");
    }
}
