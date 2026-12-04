package com.kiments.salescustomers.sales.service;

import com.kiments.salescustomers.ports.inventory.InventoryClientPort;
import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.InventoryStatus;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;

import java.util.List;
import java.util.UUID;

/**
 * Snapshot inmutable de preparación extraído dentro de la sesión transaccional de Fase 1.
 * Contiene todos los datos requeridos para la llamada HTTP a Inventario sin requerir
 * mantener transacciones de base de datos abiertas ni acceder a proxies LAZY fuera de sesión.
 */
public record SalePreparationData(
        UUID saleId,
        UUID branchId,
        String orderNumber,
        SaleDocumentType documentType,
        String seriesCode,
        InventoryStatus inventoryStatus,
        CommercialStatus commercialStatus,
        List<InventoryClientPort.SaleStockItem> stockItems
) {}
