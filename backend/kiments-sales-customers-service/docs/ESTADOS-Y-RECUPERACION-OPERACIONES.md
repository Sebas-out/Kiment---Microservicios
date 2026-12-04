# KIMENTS POS — Estados y Recuperación de Operaciones Distribuidas
## MS-03 Ventas y Clientes

---

## 1. Máquinas de Estados Ortogonales de una Venta

Una venta en KIMENTS POS maneja cuatro dimensiones de estado totalmente independientes para evitar suposiciones erróneas entre los dominios comercial, documental, fiscal y físico:

```
┌────────────────────────────────────────────────────────┐
│                      VENTA POS                         │
├────────────────────┬───────────────────┬───────────────┤
│ commercialStatus   │ internalDocStatus │ fiscalStatus  │
├────────────────────┼───────────────────┼───────────────┤
│ DRAFT              │ NONE              │ NOT_APPLICABLE│
│ CONFIRMING         │ EMITTED           │ PENDING_BILL. │
│ CONFIRMED          │ ANNULLED          │ EMITTED       │
│ CANCELLED          │                   │ REJECTED      │
└────────────────────┴───────────────────┴───────────────┘
                     │ inventoryStatus   │
                     ├───────────────────┤
                     │ PENDING           │
                     │ DEDUCTED          │
                     │ FAILED            │
                     │ RETURNED          │
                     └───────────────────┘
```

### Transiciones Comerciales Permitidas
```mermaid
stateDiagram-v2
    [*] --> DRAFT : POST /api/v1/sales (Borrador persistente)
    DRAFT --> CONFIRMING : POST /api/v1/sales/{id}/confirm
    CONFIRMING --> CONFIRMED : Descuento de stock exitoso en MS-02
    CONFIRMING --> DRAFT : Fallo de validación / conflicto de stock
    DRAFT --> CANCELLED : POST /api/v1/sales/{id}/cancel
    CONFIRMED --> CANCELLED : POST /api/v1/sales/{id}/cancel (devuelve stock)
```

---

## 2. Flujo de Confirmación Distribuida (Saga sin 2PC)

Dado que no existe una transacción ACID que abarque simultáneamente las bases de datos de `sales` y `catalog_inventory`, el proceso de confirmación se implementa mediante una secuencia con intención persistida:

```mermaid
sequenceDiagram
    autonumber
    actor Cajero as Cajero POS / Frontend
    participant MS03 as MS-03 Ventas
    participant MS02 as MS-02 Inventario

    Cajero->>MS03: POST /sales/{id}/confirm (Idempotency-Key: K1)
    activate MS03
    MS03->>MS03: Tx1: Validar pagos y marcar commercialStatus = CONFIRMING
    MS03->>MS03: Tx1: Registrar SaleOperation(INVENTORY_DEDUCT, PENDING)
    
    MS03->>MS02: POST /api/v1/stock/sales/deduct (Idempotency-Key: K1)
    activate MS02
    
    alt Descuento exitoso en Inventario
        MS02-->>MS03: 200 OK (operationId: OP-1, status: DEDUCTED)
        deactivate MS02
        MS03->>MS03: Tx2: Asignar correlativo comercial NV01-XXXX
        MS03->>MS03: Tx2: commercialStatus = CONFIRMED, inventoryStatus = DEDUCTED
        MS03->>MS03: Tx2: Registrar respuesta en IdempotencyRecord
        MS03-->>Cajero: 200 OK (Venta Confirmada con Nº Comprobante)
    else Conflicto de Stock (409 Conflict)
        MS02-->>MS03: 409 Conflict (Stock insuficiente)
        MS03->>MS03: Tx2: commercialStatus = DRAFT, inventoryStatus = FAILED
        MS03-->>Cajero: 409 Conflict (Detalle de variantes agotadas)
    else Corte de red / Timeout
        MS02--xMS03: Connection Reset / Timeout
        MS03->>MS03: Tx2: commercialStatus = CONFIRMING, status = UNCERTAIN
        MS03-->>Cajero: 503 Service Unavailable (Operación pendiente de conciliación)
    end
    deactivate MS03
```

---

## 3. Protocolo de Resiliencia y Recuperación ante Fallos

### 3.1. Idempotencia Estricta
* Si el cajero o el navegador reintenta la confirmación con la misma `Idempotency-Key`:
  1. `IdempotencyService` busca si la clave ya fue registrada.
  2. Si existe un registro previo con el mismo hash de solicitud: retorna inmediatamente la respuesta almacenada con código `200 OK`, **sin volver a descontar stock ni generar un nuevo correlativo**.
  3. Si la clave se reutiliza para un cuerpo o venta diferente: responde inmediatamente `409 Conflict` (`IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD`).

### 3.2. ¿Qué hacer si ocurre un Timeout con Inventario?
Si MS-03 envía la solicitud de descuento, pero la red se corta antes de recibir la respuesta:
1. **Regla fundamental:** MS-03 **NO** asume que falló y **NO** revierte el stock automáticamente.
2. La venta se mantiene en estado `CONFIRMING` con la operación marcada como `UNCERTAIN`.
3. Al reintentar la confirmación con la misma `Idempotency-Key`:
   * MS-02 detectará la clave en su propia tabla de idempotencia y retornará el resultado previo sin volver a descontar.
   * MS-03 completará la confirmación local limpia y exitosamente.
4. El endpoint `GET /api/v1/sales/{id}/operation-status` permite inspeccionar en cualquier momento el historial de llamadas y reintentos distribuidos.

---

## 4. Diferencia entre Devolución Física y Reembolso Financiero

* **Devolución de Mercadería (`inventoryStatus = RETURNED`):**
  * Se comunica con `POST /api/v1/stock/sales/return` en MS-02 para reingresar prendas a los saldos de la sucursal física.
* **Reembolso o Anulación Financiera:**
  * Pertenece al dominio de caja POS y tesorería comercial. No debe confundirse con la anulación fiscal SUNAT ni con la reversión física de stock.
