package com.kiments.salescustomers.sales.domain;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="sale_cancellations",schema="sales")
public class SaleCancellation {
 public enum State { WAITING_FISCAL, READY_TO_RETURN, COMPLETED, FISCAL_REJECTED, NEEDS_ATTENTION }
 @Id private UUID id;
 @Column(nullable=false,unique=true) private UUID saleId;
 @Column(nullable=false) private UUID invoiceId;
 @Column(nullable=false,length=200) private String reason;
 @Column(nullable=false) private UUID requestedBy;
 @Column(nullable=false) private boolean notDelivered;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private State state;
 @Column(length=500) private String message;
 private Instant lockedUntil;
 @Column(nullable=false) private Instant createdAt;
 @Column(nullable=false) private Instant updatedAt;
 @Version private long version;
 protected SaleCancellation(){}
 public SaleCancellation(UUID saleId,UUID invoiceId,String reason,UUID actor,boolean notDelivered){id=UUID.randomUUID();this.saleId=saleId;this.invoiceId=invoiceId;this.reason=reason;requestedBy=actor;this.notDelivered=notDelivered;state=State.WAITING_FISCAL;createdAt=updatedAt=Instant.now();}
 public UUID getId(){return id;} public UUID getSaleId(){return saleId;} public UUID getInvoiceId(){return invoiceId;} public String getReason(){return reason;} public UUID getRequestedBy(){return requestedBy;} public boolean isNotDelivered(){return notDelivered;} public State getState(){return state;} public String getMessage(){return message;} public Instant getUpdatedAt(){return updatedAt;} public Instant getLockedUntil(){return lockedUntil;}
 public void lease(Instant until){lockedUntil=until;updatedAt=Instant.now();}
 public void update(State state,String message){this.state=state;this.message=message;updatedAt=Instant.now();}
}
