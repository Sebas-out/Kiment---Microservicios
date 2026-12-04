package com.kiments.billing.worker;

import com.kiments.billing.config.BillingProperties;
import com.kiments.billing.invoice.Invoice;
import com.kiments.billing.invoice.InvoicePersistenceTxService;
import com.kiments.billing.invoice.InvoiceType;
import com.kiments.billing.sunat.config.BoletaDispatchMode;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/**
 * Calcula plazos legales diferenciados en America/Lima según normativa SUNAT SEE del Contribuyente:
 * - Factura electrónica (01): 3 días calendario desde el día siguiente de emisión (R.S. 000003-2023/SUNAT).
 * - Boleta individual (03): 5 días calendario desde el día siguiente de emisión.
 * - Resumen Diario (RC): 7 días calendario desde el día siguiente de emisión de las boletas.
 * - Comunicación de Baja (RA): 7 días calendario desde el día siguiente de emisión/aceptación.
 */
@Service
public class FiscalDeadlineService {

    public enum AlertLevel {
        NONE,
        WARNING,
        CRITICAL,
        EXPIRED
    }

    public record DeadlineEvaluation(
            Instant deadlineAt,
            AlertLevel alertLevel,
            boolean expired,
            int priority,
            String guidanceMessage
    ) {}

    private final BillingProperties properties;
    private final Clock clock;

    public FiscalDeadlineService(BillingProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public Instant computeInvoiceDeadline(Invoice invoice) {
        int days = resolveDaysForInvoice(invoice);
        return endOfLimaDay(invoice.getIssueDate().plusDays(days));
    }

    public Instant computeSummaryDeadline(LocalDate referenceDate) {
        int days = properties.sunat() != null ? properties.sunat().effectiveSummaryDeadlineDays() : 7;
        return endOfLimaDay(referenceDate.plusDays(days));
    }

    public Instant computeVoidDeadline(LocalDate referenceDate) {
        int days = properties.sunat() != null ? properties.sunat().effectiveVoidDeadlineDays() : 7;
        return endOfLimaDay(referenceDate.plusDays(days));
    }

    public DeadlineEvaluation evaluate(Instant deadlineAt) {
        if (deadlineAt == null) {
            return new DeadlineEvaluation(null, AlertLevel.NONE, false, 0, null);
        }
        Instant now = clock.instant();
        if (now.isAfter(deadlineAt)) {
            return new DeadlineEvaluation(
                    deadlineAt,
                    AlertLevel.EXPIRED,
                    true,
                    200,
                    "Plazo vencido: requiere revisión del procedimiento fiscal aplicable. No alterar fecha ni numeración."
            );
        }
        long warningHours = properties.sunat() != null ? properties.sunat().effectiveDeadlineWarningHours() : 24;
        Duration remaining = Duration.between(now, deadlineAt);
        if (remaining.toHours() <= 6) {
            return new DeadlineEvaluation(
                    deadlineAt,
                    AlertLevel.CRITICAL,
                    false,
                    150,
                    "Vence en menos de 6 horas ante SUNAT; prioridad elevada para envío/reconciliación."
            );
        }
        if (remaining.toHours() <= warningHours) {
            return new DeadlineEvaluation(
                    deadlineAt,
                    AlertLevel.WARNING,
                    false,
                    100,
                    "Próximo a vencer plazo normativo SUNAT; prioridad elevada."
            );
        }
        return new DeadlineEvaluation(deadlineAt, AlertLevel.NONE, false, 10, null);
    }

    private int resolveDaysForInvoice(Invoice inv) {
        if (inv.getDocumentType() == InvoiceType.FACTURA) {
            return properties.sunat() != null ? properties.sunat().effectiveFacturaDeadlineDays() : 3;
        }
        if (inv.getDispatchMode() == BoletaDispatchMode.RESUMEN_DIARIO) {
            return properties.sunat() != null ? properties.sunat().effectiveSummaryDeadlineDays() : 7;
        }
        return properties.sunat() != null ? properties.sunat().effectiveBoletaIndividualDeadlineDays() : 5;
    }

    private Instant endOfLimaDay(LocalDate targetDate) {
        return ZonedDateTime.of(targetDate, LocalTime.of(23, 59, 59), InvoicePersistenceTxService.LIMA_ZONE).toInstant();
    }
}
