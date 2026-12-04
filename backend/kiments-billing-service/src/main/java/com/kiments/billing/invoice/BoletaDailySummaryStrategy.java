package com.kiments.billing.invoice;

import com.kiments.billing.sunat.client.SunatDispatchResult;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import org.springframework.stereotype.Component;

/**
 * Estrategia para Boletas de Venta bajo modalidad Resumen Diario (sendSummary).
 * La boleta se firma y empaqueta localmente y permanece en PENDING hasta su inclusión en un lote RC.
 */
@Component
public class BoletaDailySummaryStrategy implements EmissionStrategy {

    @Override
    public boolean supports(Invoice invoice) {
        return invoice.getDocumentType() == InvoiceType.BOLETA
                && invoice.getDispatchMode() == BoletaDispatchMode.RESUMEN_DIARIO;
    }

    @Override
    public SunatDispatchResult dispatch(DispatchContext context) {
        return new SunatDispatchResult.TicketInProcess(
                "DEFERRED_TO_DAILY_SUMMARY",
                "Boleta emitida y firmada localmente; pendiente de envío en Resumen Diario (sendSummary)."
        );
    }
}
