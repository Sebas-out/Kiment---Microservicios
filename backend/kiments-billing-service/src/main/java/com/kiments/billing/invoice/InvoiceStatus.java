package com.kiments.billing.invoice;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Máquina de estados explícita del ciclo de vida fiscal de un comprobante ante SUNAT.
 */
public enum InvoiceStatus {
    PENDING,
    PROCESSING,
    SENT_PENDING_TICKET,
    ACCEPTED,
    ACCEPTED_WITH_OBSERVATIONS,
    REJECTED,
    UNKNOWN,
    VOID_PENDING,
    VOIDED;

    private static final Map<InvoiceStatus, Set<InvoiceStatus>> ALLOWED_TRANSITIONS = Map.of(
            PENDING, EnumSet.of(PROCESSING, ACCEPTED, ACCEPTED_WITH_OBSERVATIONS, REJECTED, UNKNOWN),
            PROCESSING, EnumSet.of(SENT_PENDING_TICKET, ACCEPTED, ACCEPTED_WITH_OBSERVATIONS, REJECTED, UNKNOWN),
            SENT_PENDING_TICKET, EnumSet.of(ACCEPTED, ACCEPTED_WITH_OBSERVATIONS, REJECTED, UNKNOWN),
            UNKNOWN, EnumSet.of(PROCESSING, ACCEPTED, ACCEPTED_WITH_OBSERVATIONS, REJECTED, SENT_PENDING_TICKET, VOID_PENDING, VOIDED),
            ACCEPTED, EnumSet.of(VOID_PENDING),
            ACCEPTED_WITH_OBSERVATIONS, EnumSet.of(VOID_PENDING),
            VOID_PENDING, EnumSet.of(VOIDED, ACCEPTED, ACCEPTED_WITH_OBSERVATIONS, UNKNOWN),
            REJECTED, EnumSet.noneOf(InvoiceStatus.class),
            VOIDED, EnumSet.noneOf(InvoiceStatus.class)
    );

    public boolean canTransitionTo(InvoiceStatus next) {
        if (this == next) {
            return true;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(this, Set.of()).contains(next);
    }

    public boolean isTerminalAccepted() {
        return this == ACCEPTED || this == ACCEPTED_WITH_OBSERVATIONS;
    }

    public boolean isReconcilable() {
        return this == UNKNOWN || this == PROCESSING || this == SENT_PENDING_TICKET || this == VOID_PENDING;
    }
}
