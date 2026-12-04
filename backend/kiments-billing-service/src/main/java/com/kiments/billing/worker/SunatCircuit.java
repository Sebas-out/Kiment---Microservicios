package com.kiments.billing.worker;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="sunat_circuit_states",schema="billing")
public class SunatCircuit {
 @Id String circuitKey;
 String environment; String endpointKind; String state="CLOSED";
 int consecutiveFailures; Instant openedAt; Instant nextProbeAt;
 boolean halfOpenInFlight; int halfOpenSuccesses; String lastFailureCode; String lastFailureDetail;
 Instant updatedAt;
 protected SunatCircuit() {}
 SunatCircuit(String key,String env,String kind){circuitKey=key;environment=env;endpointKind=kind;updatedAt=Instant.now();}
}
