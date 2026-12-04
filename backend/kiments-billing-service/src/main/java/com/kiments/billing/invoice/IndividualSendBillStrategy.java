package com.kiments.billing.invoice;

import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.client.SunatGatewayPort;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.IntegrationMode;
import org.springframework.stereotype.Component;

@Component
public class IndividualSendBillStrategy implements EmissionStrategy {

    private final SunatGatewayPort sunatGateway;

    public IndividualSendBillStrategy(SunatGatewayPort sunatGateway) {
        this.sunatGateway = sunatGateway;
    }

    @Override
    public boolean supports(Invoice invoice) {
        return invoice.getDocumentType() == InvoiceType.FACTURA
                || invoice.getDispatchMode() == BoletaDispatchMode.INDIVIDUAL;
    }

    @Override
    public SunatDispatchResult dispatch(DispatchContext context) {
        Invoice inv = context.invoice();
        if (inv.getIntegrationMode() == IntegrationMode.SIMULADO) {
            return new SunatDispatchResult.SimulatedAccepted(
                    "Comprobante simulado localmente (" + inv.getEnvironment() + "). No enviado a SUNAT.");
        }

        return sunatGateway.sendBill(new SunatGatewayPort.DispatchRequest(
                context.zipFileName(),
                context.zipBytes(),
                context.billEndpointUrl(),
                inv.getIssuerRuc(),
                context.solUser(),
                context.solPassword()
        ));
    }
}
