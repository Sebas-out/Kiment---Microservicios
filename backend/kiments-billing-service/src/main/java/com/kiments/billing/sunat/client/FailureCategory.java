package com.kiments.billing.sunat.client;

/**
 * Clasificación explícita de fallos y resultados en la comunicación con SUNAT.
 * Permite distinguir fallos previos a transmitir de resultados inciertos que prohíben reenvío ciego.
 */
public enum FailureCategory {
    NONE,
    PRE_TRANSMISSION_FAILURE,
    UNCERTAIN_AFTER_SEND,
    PROVIDER_TRANSIENT_ERROR,
    TAX_REJECTED,
    CONFIG_OR_CREDENTIAL_ERROR,
    BETA_CONSULT_UNSUPPORTED,
    DEADLINE_EXCEEDED
}
