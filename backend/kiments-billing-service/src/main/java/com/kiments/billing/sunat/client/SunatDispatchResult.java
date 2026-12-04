package com.kiments.billing.sunat.client;

import java.util.List;

public sealed interface SunatDispatchResult permits
        SunatDispatchResult.Accepted,
        SunatDispatchResult.Rejected,
        SunatDispatchResult.TicketReceived,
        SunatDispatchResult.TicketInProcess,
        SunatDispatchResult.PreTransmissionFailure,
        SunatDispatchResult.ProviderTransientFailure,
        SunatDispatchResult.ConfigurationFailure,
        SunatDispatchResult.UncertainTransport,
        SunatDispatchResult.SimulatedAccepted {

    record Accepted(
            String responseCode,
            String description,
            List<String> notes,
            byte[] cdrZipBytes,
            byte[] cdrXmlBytes
    ) implements SunatDispatchResult {
        public boolean hasObservations() {
            return notes != null && !notes.isEmpty();
        }
    }

    record Rejected(
            String errorCode,
            String description,
            byte[] cdrZipBytes,
            byte[] cdrXmlBytes
    ) implements SunatDispatchResult {}

    record TicketReceived(
            String ticket
    ) implements SunatDispatchResult {}

    record TicketInProcess(
            String statusCode,
            String detail
    ) implements SunatDispatchResult {}

    /** Fallo comprobado antes de abrir o transmitir por el socket (reintento seguro). */
    record PreTransmissionFailure(
            String errorCode,
            String detail,
            Long retryAfterSeconds
    ) implements SunatDispatchResult {}

    /** Indisponibilidad o límite temporal reportado por SUNAT (HTTP 429, Fault 0200-0499). */
    record ProviderTransientFailure(
            String errorCode,
            String detail,
            Long retryAfterSeconds
    ) implements SunatDispatchResult {}

    /** Error de credenciales SOL, certificado o configuración (requiere intervención admin). */
    record ConfigurationFailure(
            String errorCode,
            String detail
    ) implements SunatDispatchResult {}

    /** Resultado incierto posterior al inicio de transmisión (prohibido reenvío ciego). */
    record UncertainTransport(
            String errorCode,
            String detail,
            boolean transientRetryable,
            Long retryAfterSeconds
    ) implements SunatDispatchResult {
        public UncertainTransport(String errorCode, String detail, boolean transientRetryable) {
            this(errorCode, detail, transientRetryable, null);
        }
    }

    record SimulatedAccepted(
            String detail
    ) implements SunatDispatchResult {}
}
