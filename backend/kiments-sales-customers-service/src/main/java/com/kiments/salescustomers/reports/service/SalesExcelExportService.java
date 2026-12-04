package com.kiments.salescustomers.reports.service;

import com.kiments.salescustomers.exception.ApiException;
import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.PriceType;
import com.kiments.salescustomers.sales.domain.Sale;
import com.kiments.salescustomers.sales.domain.SaleDocumentType;
import com.kiments.salescustomers.sales.domain.SaleItem;
import com.kiments.salescustomers.sales.domain.SalePayment;
import com.kiments.salescustomers.sales.repository.SaleRepository;
import com.kiments.salescustomers.sales.repository.SaleSpecifications;
import com.kiments.salescustomers.security.BranchSecurityService;
import com.kiments.salescustomers.shared.MoneyUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class SalesExcelExportService {

    public static final ZoneId LIMA_ZONE = ZoneId.of("America/Lima");

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(LIMA_ZONE);

    private static final int HEADER_ROW = 4;

    private final SaleRepository saleRepository;
    private final BranchSecurityService securityService;

    public SalesExcelExportService(SaleRepository saleRepository,
                                  BranchSecurityService securityService) {
        this.saleRepository = saleRepository;
        this.securityService = securityService;
    }

    public record ExportDateRange(LocalDate startDate, LocalDate endDate, Instant fromInstant, Instant toInstant) {}

    /**
     * Resuelve el rango comercial en America/Lima para exportación Excel.
     * Por defecto exporta únicamente el día actual (Hoy en America/Lima), evitando volcar todo el historial.
     */
    public ExportDateRange resolveExportDateRange(LocalDate fromDate, LocalDate toDate) {
        LocalDate todayLima = LocalDate.now(LIMA_ZONE);
        LocalDate start;
        LocalDate end;

        if (fromDate == null && toDate == null) {
            start = todayLima;
            end = todayLima;
        } else if (fromDate != null && toDate == null) {
            start = fromDate;
            end = todayLima.isBefore(fromDate) ? fromDate : todayLima;
        } else if (fromDate == null) {
            start = toDate;
            end = toDate;
        } else {
            if (fromDate.isAfter(toDate)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE",
                        "La fecha inicial (from) no puede ser posterior a la fecha final (to)");
            }
            start = fromDate;
            end = toDate;
        }

        Instant fromInstant = start.atStartOfDay(LIMA_ZONE).toInstant();
        Instant toInstant = end.plusDays(1).atStartOfDay(LIMA_ZONE).toInstant().minusNanos(1);
        return new ExportDateRange(start, end, fromInstant, toInstant);
    }

    public record ExportFilters(String query,String orderNumber,Long orderSequence,UUID customerId,UUID sellerId,SaleDocumentType documentType,CommercialStatus status){}
    @Transactional(readOnly=true)
    public byte[] exportSalesExcel(UUID branchId,LocalDate fromDate,LocalDate toDate){return exportSalesExcel(branchId,fromDate,toDate,new ExportFilters(null,null,null,null,null,null,null));}
    @Transactional(readOnly = true)
    public byte[] exportSalesExcel(UUID branchId, LocalDate fromDate, LocalDate toDate,ExportFilters filters) {
        UUID branchScope = securityService.resolveBranchScope(branchId);
        ExportDateRange range = resolveExportDateRange(fromDate, toDate);

        Specification<Sale> spec = SaleSpecifications.filterHistory(
                filters.query(),filters.orderNumber(),filters.orderSequence(),filters.customerId(),securityService.resolveSellerScope(filters.sellerId()),branchScope,filters.documentType(),filters.status(),range.fromInstant(),range.toInstant()
        );
        List<Sale> sales = saleRepository.findAll(
                spec,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))
        );

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = createStyles(workbook);

            buildSalesDetailSheet(workbook, styles, sales, range, branchScope);
            buildSalesItemsSheet(workbook, styles, sales, range, branchScope);

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Error al exportar reporte comercial de ventas a Excel", e);
        }
    }

    private void buildSalesDetailSheet(Workbook workbook, Styles styles, List<Sale> sales, ExportDateRange range, UUID branchScope) {
        Sheet sheet = workbook.createSheet("Detalle Ventas");
        String[] headers = {
                "Pedido", "Fecha y Hora (Lima)", "Comprobante", "Serie / Correlativo",
                "Estado", "Cliente", "Doc. Cliente", "Vendedor", "Sucursal",
                "Unidades", "Pagos", "Subtotal (S/)", "Descuento (S/)", "Total (S/)", "Motivo Anulación", "Ref. Orden"
        };

        addHeading(sheet, styles, range, branchScope, sales, headers.length);
        Row headerRow = sheet.createRow(HEADER_ROW);
        headerRow.setHeightInPoints(24);
        for (int col = 0; col < headers.length; col++) {
            Cell cell = headerRow.createCell(col);
            cell.setCellValue(headers[col]);
            cell.setCellStyle(styles.headerStyle());
        }

        int rowIdx = HEADER_ROW + 1;
        StatusAccumulator confirmedAcc = new StatusAccumulator();
        StatusAccumulator cancelledAcc = new StatusAccumulator();
        StatusAccumulator draftAcc = new StatusAccumulator();

        for (Sale sale : sales) {
            Row row = sheet.createRow(rowIdx++);
            int units = sale.getItems().stream().mapToInt(SaleItem::getQuantity).sum();
            String paymentsSummary = formatPayments(sale.getPayments());
            String docRef = formatCustomerDoc(sale);
            String seriesOrNumber = formatSeriesCorrelative(sale);

            int col = 0;
            writeOrderSequenceCell(row, col++, sale.getOrderSequence(), styles.orderStyle());
            writeSafeTextCell(row, col++, DATE_TIME_FORMATTER.format(sale.getCreatedAt()));
            writeSafeTextCell(row, col++, formatDocumentType(sale.getDocumentType()));
            writeSafeTextCell(row, col++, seriesOrNumber);
            writeSafeTextCell(row, col++, formatCommercialStatus(sale.getCommercialStatus()));
            writeSafeTextCell(row, col++, sale.getCustomerNameSnapshot());
            writeSafeTextCell(row, col++, docRef);
            writeSafeTextCell(row, col++, sale.getSellerNameSnapshot());
            writeSafeTextCell(row, col++, sale.getBranchNameSnapshot());
            writeNumericCell(row, col++, units, styles.integerStyle());
            writeSafeTextCell(row, col++, paymentsSummary);
            writeNumericCell(row, col++, sale.getSubtotal().doubleValue(), styles.moneyStyle());
            writeNumericCell(row, col++, sale.getDiscountAmount().doubleValue(), styles.moneyStyle());
            writeNumericCell(row, col++, sale.getTotal().doubleValue(), styles.moneyStyle());
            writeSafeTextCell(row, col++, sale.getCancelReason() != null ? sale.getCancelReason() : "");
            writeSafeTextCell(row, col++, sale.getOrderNumber());

            if (sale.getCommercialStatus() == CommercialStatus.CONFIRMED) {
                confirmedAcc.add(units, sale.getSubtotal(), sale.getDiscountAmount(), sale.getTotal());
            } else if (sale.getCommercialStatus() == CommercialStatus.CANCELLED) {
                cancelledAcc.add(units, sale.getSubtotal(), sale.getDiscountAmount(), sale.getTotal());
            } else {
                draftAcc.add(units, sale.getSubtotal(), sale.getDiscountAmount(), sale.getTotal());
            }
        }

        int lastDataRow = Math.max(HEADER_ROW, rowIdx - 1);
        sheet.createFreezePane(1, HEADER_ROW + 1);
        sheet.setAutoFilter(new CellRangeAddress(HEADER_ROW, lastDataRow, 0, headers.length - 1));

        // Fila separadora y fila(s) de totales excluyendo borradores y anuladas del total vendido
        rowIdx++;
        writeSalesTotalRow(sheet, rowIdx++, "TOTAL VENDIDO (Confirmadas)", confirmedAcc, styles.totalLabelStyle(), styles.totalIntegerStyle(), styles.totalMoneyStyle());
        if (cancelledAcc.count > 0) {
            writeSalesTotalRow(sheet, rowIdx++, "Total Anuladas (excluidas del total vendido)", cancelledAcc, styles.mutedLabelStyle(), styles.mutedIntegerStyle(), styles.mutedMoneyStyle());
        }
        if (draftAcc.count > 0) {
            writeSalesTotalRow(sheet, rowIdx, "Total Borradores / En confirmación (excluidos)", draftAcc, styles.mutedLabelStyle(), styles.mutedIntegerStyle(), styles.mutedMoneyStyle());
        }

        finishSheet(sheet, lastDataRow, headers.length, sheet.getSheetName().equals("Detalle Ventas") ? 4 : 3);
    }

    private void buildSalesItemsSheet(Workbook workbook, Styles styles, List<Sale> sales, ExportDateRange range, UUID branchScope) {
        Sheet sheet = workbook.createSheet("Items Venta");
        String[] headers = {
                "Pedido", "Comprobante", "Fecha y Hora (Lima)", "Estado", "Cliente",
                "Producto", "SKU", "Color", "Talla", "Tipo Precio",
                "Cantidad", "Precio (S/)", "Descuento (S/)", "Total (S/)"
        };

        addHeading(sheet, styles, range, branchScope, sales, headers.length);
        Row headerRow = sheet.createRow(HEADER_ROW);
        headerRow.setHeightInPoints(24);
        for (int col = 0; col < headers.length; col++) {
            Cell cell = headerRow.createCell(col);
            cell.setCellValue(headers[col]);
            cell.setCellStyle(styles.headerStyle());
        }

        int rowIdx = HEADER_ROW + 1;
        StatusAccumulator confirmedAcc = new StatusAccumulator();
        StatusAccumulator cancelledAcc = new StatusAccumulator();
        StatusAccumulator draftAcc = new StatusAccumulator();

        for (Sale sale : sales) {
            String comprobanteLabel = formatItemComprobante(sale);
            String fechaStr = DATE_TIME_FORMATTER.format(sale.getCreatedAt());
            String estadoStr = formatCommercialStatus(sale.getCommercialStatus());

            for (SaleItem item : sale.getItems()) {
                Row row = sheet.createRow(rowIdx++);
                int col = 0;
                writeOrderSequenceCell(row, col++, sale.getOrderSequence(), styles.orderStyle());
                writeSafeTextCell(row, col++, comprobanteLabel);
                writeSafeTextCell(row, col++, fechaStr);
                writeSafeTextCell(row, col++, estadoStr);
                writeSafeTextCell(row, col++, sale.getCustomerNameSnapshot());
                writeSafeTextCell(row, col++, item.getProductNameSnapshot());
                writeSafeTextCell(row, col++, item.getSkuSnapshot());
                writeSafeTextCell(row, col++, item.getColorNameSnapshot());
                writeSafeTextCell(row, col++, item.getSizeNameSnapshot());
                writeSafeTextCell(row, col++, formatPriceType(item.getPriceType()));
                writeNumericCell(row, col++, item.getQuantity(), styles.integerStyle());
                writeNumericCell(row, col++, item.getUnitPrice().doubleValue(), styles.moneyStyle());
                writeNumericCell(row, col++, item.getDiscountAmount().doubleValue(), styles.moneyStyle());
                writeNumericCell(row, col++, item.getTotal().doubleValue(), styles.moneyStyle());

                if (sale.getCommercialStatus() == CommercialStatus.CONFIRMED) {
                    confirmedAcc.add(item.getQuantity(), BigDecimal.ZERO, item.getDiscountAmount(), item.getTotal());
                } else if (sale.getCommercialStatus() == CommercialStatus.CANCELLED) {
                    cancelledAcc.add(item.getQuantity(), BigDecimal.ZERO, item.getDiscountAmount(), item.getTotal());
                } else {
                    draftAcc.add(item.getQuantity(), BigDecimal.ZERO, item.getDiscountAmount(), item.getTotal());
                }
            }
        }

        int lastDataRow = Math.max(HEADER_ROW, rowIdx - 1);
        sheet.createFreezePane(1, HEADER_ROW + 1);
        sheet.setAutoFilter(new CellRangeAddress(HEADER_ROW, lastDataRow, 0, headers.length - 1));

        rowIdx++;
        writeItemsTotalRow(sheet, rowIdx++, "TOTAL VENDIDO (Ítems confirmados)", confirmedAcc, styles.totalLabelStyle(), styles.totalIntegerStyle(), styles.totalMoneyStyle());
        if (cancelledAcc.count > 0) {
            writeItemsTotalRow(sheet, rowIdx++, "Ítems Anulados (excluidos del total vendido)", cancelledAcc, styles.mutedLabelStyle(), styles.mutedIntegerStyle(), styles.mutedMoneyStyle());
        }
        if (draftAcc.count > 0) {
            writeItemsTotalRow(sheet, rowIdx, "Ítems en Borrador / Confirmando (excluidos)", draftAcc, styles.mutedLabelStyle(), styles.mutedIntegerStyle(), styles.mutedMoneyStyle());
        }

        finishSheet(sheet, lastDataRow, headers.length, sheet.getSheetName().equals("Detalle Ventas") ? 4 : 3);
    }

    private void writeSalesTotalRow(Sheet sheet,
                                    int rowIdx,
                                    String label,
                                    StatusAccumulator acc,
                                    CellStyle labelStyle,
                                    CellStyle intStyle,
                                    CellStyle moneyStyle) {
        Row row = sheet.createRow(rowIdx);
        Cell labelCell = row.createCell(0);
        labelCell.setCellValue(label + " (" + acc.count + ")");
        labelCell.setCellStyle(labelStyle);
        sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 8));
        row.setHeightInPoints(25);

        writeNumericCell(row, 9, acc.units, intStyle);
        writeNumericCell(row, 11, MoneyUtils.scale(acc.subtotal).doubleValue(), moneyStyle);
        writeNumericCell(row, 12, MoneyUtils.scale(acc.discount).doubleValue(), moneyStyle);
        writeNumericCell(row, 13, MoneyUtils.scale(acc.total).doubleValue(), moneyStyle);
    }

    private void writeItemsTotalRow(Sheet sheet,
                                    int rowIdx,
                                    String label,
                                    StatusAccumulator acc,
                                    CellStyle labelStyle,
                                    CellStyle intStyle,
                                    CellStyle moneyStyle) {
        Row row = sheet.createRow(rowIdx);
        Cell labelCell = row.createCell(0);
        labelCell.setCellValue(label + " (" + acc.count + " líneas)");
        labelCell.setCellStyle(labelStyle);
        sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 9));
        row.setHeightInPoints(25);

        writeNumericCell(row, 10, acc.units, intStyle);
        writeNumericCell(row, 12, MoneyUtils.scale(acc.discount).doubleValue(), moneyStyle);
        writeNumericCell(row, 13, MoneyUtils.scale(acc.total).doubleValue(), moneyStyle);
    }

    private void writeOrderSequenceCell(Row row, int column, Long orderSequence, CellStyle integerStyle) {
        if (orderSequence != null) {
            writeNumericCell(row, column, orderSequence, integerStyle);
        } else {
            writeSafeTextCell(row, column, "-");
        }
    }

    private String formatPayments(List<SalePayment> payments) {
        if (payments == null || payments.isEmpty()) {
            return "Sin pagos";
        }
        return payments.stream()
                .map(p -> {
                    String base = p.getPaymentMethodNameSnapshot() + ": S/ " + MoneyUtils.scale(p.getAmountApplied());
                    return p.getOperationCode() != null && !p.getOperationCode().isBlank()
                            ? base + " (" + p.getOperationCode().trim() + ")"
                            : base;
                })
                .collect(Collectors.joining(" | "));
    }

    private String formatCustomerDoc(Sale sale) {
        if (sale.getCustomerDocNumSnapshot() == null || sale.getCustomerDocNumSnapshot().isBlank()) {
            return sale.getCustomerDocTypeSnapshot() != null ? sale.getCustomerDocTypeSnapshot() : "-";
        }
        return sale.getCustomerDocTypeSnapshot() + " " + sale.getCustomerDocNumSnapshot();
    }

    private String formatSeriesCorrelative(Sale sale) {
        if (sale.getDocumentNumber() != null && !sale.getDocumentNumber().isBlank()) {
            return sale.getDocumentNumber();
        }
        if (sale.getSeriesCode() != null && !sale.getSeriesCode().isBlank()) {
            return sale.getSeriesCode() + " (Sin emitir)";
        }
        return "-";
    }

    private String formatItemComprobante(Sale sale) {
        String docLabel = formatDocumentType(sale.getDocumentType());
        if (sale.getDocumentNumber() != null && !sale.getDocumentNumber().isBlank()) {
            return docLabel + " " + sale.getDocumentNumber();
        }
        return docLabel + " (Sin emitir)";
    }

    private String formatDocumentType(SaleDocumentType type) {
        if (type == null) {
            return "-";
        }
        return switch (type) {
            case NOTA_DE_VENTA -> "Nota de Venta";
            case BOLETA -> "Boleta";
            case FACTURA -> "Factura";
        };
    }

    private String formatCommercialStatus(CommercialStatus status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case DRAFT -> "Borrador";
            case CONFIRMING -> "Confirmando";
            case CONFIRMED -> "Confirmada";
            case CANCELLED -> "Anulada";
        };
    }

    private String formatPriceType(PriceType priceType) {
        if (priceType == null) {
            return "-";
        }
        return priceType == PriceType.WHOLESALE ? "Por mayor" : "Regular";
    }

    private void addHeading(Sheet sheet, Styles styles, ExportDateRange range, UUID branchScope, List<Sale> sales, int columns) {
        sheet.createRow(0).setHeightInPoints(8);
        Row title = sheet.createRow(1);
        title.setHeightInPoints(31);
        for (int col = 0; col < columns; col++) title.createCell(col).setCellStyle(styles.titleStyle());
        title.getCell(0).setCellValue("KIMENTS  |  REPORTE DE VENTAS");
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, columns - 1));
        Row metadata = sheet.createRow(2);
        metadata.setHeightInPoints(27);
        String branch = branchScope == null ? "Todas las sucursales autorizadas"
                : sales.stream().map(Sale::getBranchNameSnapshot).filter(name -> name != null && !name.isBlank()).findFirst().orElse("Sucursal seleccionada");
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        String period = range.startDate().format(date) + (range.startDate().equals(range.endDate()) ? "" : " — " + range.endDate().format(date));
        writeSafeTextCell(metadata, 0, sheet.getSheetName() + "  ·  " + period + "  ·  " + branch + "  ·  Hora de Lima / Importes en soles");
        metadata.getCell(0).setCellStyle(styles.metaStyle());
        sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, columns - 1));
        sheet.createRow(3).setHeightInPoints(10);
    }

    private void finishSheet(Sheet sheet, int lastDataRow, int columns, int statusColumn) {
        Workbook workbook = sheet.getWorkbook();
        Map<String, CellStyle> rowStyles = new HashMap<>();
        Font bodyFont = workbook.createFont(); bodyFont.setFontName("Calibri"); bodyFont.setFontHeightInPoints((short) 11);
        for (int index = HEADER_ROW + 1; index <= lastDataRow; index++) {
            Row row = sheet.getRow(index); row.setHeightInPoints(31);
            for (int col = 0; col < columns; col++) {
                Cell cell = row.getCell(col, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                String key = cell.getCellStyle().getIndex() + ":" + (index % 2);
                CellStyle style = rowStyles.computeIfAbsent(key, ignored -> {
                    CellStyle result = workbook.createCellStyle(); result.cloneStyleFrom(cell.getCellStyle());
                    result.setFont(bodyFont); result.setVerticalAlignment(VerticalAlignment.CENTER);
                    result.setWrapText(true);
                    fill(result, key.endsWith(":0") ? "F4F7FB" : "FFFFFF");
                    result.setBorderBottom(BorderStyle.HAIR); result.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
                    return result;
                });
                cell.setCellStyle(style);
            }
            Cell state = row.getCell(statusColumn);
            String status = state.getStringCellValue();
            String key = "status:" + status;
            CellStyle stateStyle = rowStyles.computeIfAbsent(key, ignored -> {
                CellStyle result = workbook.createCellStyle(); result.cloneStyleFrom(state.getCellStyle());
                Font font = workbook.createFont(); font.setFontName("Calibri"); font.setFontHeightInPoints((short) 10); font.setBold(true);
                font.setColor((status.equals("Confirmada") ? IndexedColors.DARK_GREEN : status.equals("Anulada") ? IndexedColors.DARK_RED : IndexedColors.BROWN).getIndex());
                result.setFont(font); result.setAlignment(HorizontalAlignment.CENTER);
                fill(result, status.equals("Confirmada") ? "E7F5EE" : status.equals("Anulada") ? "FFF0F3" : "FFF6DF");
                return result;
            });
            state.setCellStyle(stateStyle);
        }
        int[] widths = sheet.getSheetName().equals("Detalle Ventas")
                ? new int[]{11, 23, 20, 22, 16, 31, 23, 32, 29, 12, 39, 18, 18, 18, 28, 25}
                : new int[]{11, 34, 23, 16, 31, 32, 26, 19, 13, 17, 12, 18, 18, 18};
        for (int col = 0; col < columns; col++) sheet.setColumnWidth(col, widths[col] * 256);
        sheet.setDisplayGridlines(false);
        sheet.setRepeatingRows(new CellRangeAddress(HEADER_ROW, HEADER_ROW, -1, -1));
        sheet.setFitToPage(true);
        PrintSetup print = sheet.getPrintSetup(); print.setLandscape(true); print.setPaperSize(PrintSetup.A3_PAPERSIZE); print.setFitWidth((short) 1); print.setFitHeight((short) 0);
        workbook.setPrintArea(workbook.getSheetIndex(sheet), 0, columns - 1, 0, sheet.getLastRowNum());
        sheet.getFooter().setLeft("KIMENTS · " + sheet.getSheetName());
        sheet.getFooter().setRight("Página &P de &N");
        sheet.setZoom(90);
    }

    private void fill(CellStyle style, String rgb) {
        ((XSSFCellStyle) style).setFillForegroundColor(new XSSFColor(java.util.HexFormat.of().parseHex(rgb), new DefaultIndexedColorMap()));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }

    /**
     * Sanitización estricta contra inyección de fórmulas CSV/Excel:
     * si el texto inicia con =, +, -, @, tabulador o salto de línea se antepone apóstrofe.
     */
    private void writeSafeTextCell(Row row, int column, String text) {
        Cell cell = row.createCell(column);
        if (text == null) {
            cell.setCellValue("");
            return;
        }
        String trimmed = text.trim();
        if (!trimmed.isEmpty() && isFormulaPrefix(trimmed.charAt(0))) {
            cell.setCellValue("'" + trimmed);
        } else {
            cell.setCellValue(trimmed);
        }
    }

    private boolean isFormulaPrefix(char ch) {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r';
    }

    private void writeNumericCell(Row row, int column, double value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private Styles createStyles(Workbook workbook) {
        DataFormat dataFormat = workbook.createDataFormat();
        short moneyFmt = dataFormat.getFormat("\"S/ \"#,##0.00");
        short intFmt = dataFormat.getFormat("#,##0");

        Font headerFont = workbook.createFont();
        headerFont.setFontName("Calibri");
        headerFont.setFontHeightInPoints((short) 10);
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());

        CellStyle headerStyle = workbook.createCellStyle();
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);
        headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
        headerStyle.setWrapText(true);
        fill(headerStyle, "1D2B43");

        CellStyle moneyStyle = workbook.createCellStyle();
        moneyStyle.setDataFormat(moneyFmt);
        moneyStyle.setAlignment(HorizontalAlignment.RIGHT);

        CellStyle integerStyle = workbook.createCellStyle();
        integerStyle.setDataFormat(intFmt);
        integerStyle.setAlignment(HorizontalAlignment.RIGHT);

        Font totalFont = workbook.createFont();
        totalFont.setBold(true);

        CellStyle totalLabelStyle = workbook.createCellStyle();
        totalLabelStyle.setFont(totalFont);
        totalLabelStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        totalLabelStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        CellStyle totalMoneyStyle = workbook.createCellStyle();
        totalMoneyStyle.setFont(totalFont);
        totalMoneyStyle.setDataFormat(moneyFmt);
        totalMoneyStyle.setAlignment(HorizontalAlignment.RIGHT);
        totalMoneyStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        totalMoneyStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        CellStyle totalIntegerStyle = workbook.createCellStyle();
        totalIntegerStyle.setFont(totalFont);
        totalIntegerStyle.setDataFormat(intFmt);
        totalIntegerStyle.setAlignment(HorizontalAlignment.RIGHT);
        totalIntegerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        totalIntegerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        Font mutedFont = workbook.createFont();
        mutedFont.setItalic(true);
        mutedFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

        CellStyle mutedLabelStyle = workbook.createCellStyle();
        mutedLabelStyle.setFont(mutedFont);

        CellStyle mutedMoneyStyle = workbook.createCellStyle();
        mutedMoneyStyle.setFont(mutedFont);
        mutedMoneyStyle.setDataFormat(moneyFmt);
        mutedMoneyStyle.setAlignment(HorizontalAlignment.RIGHT);

        CellStyle mutedIntegerStyle = workbook.createCellStyle();
        mutedIntegerStyle.setFont(mutedFont);
        mutedIntegerStyle.setDataFormat(intFmt);
        mutedIntegerStyle.setAlignment(HorizontalAlignment.RIGHT);

        CellStyle orderStyle = workbook.createCellStyle(); orderStyle.cloneStyleFrom(integerStyle);
        orderStyle.setDataFormat(dataFormat.getFormat("\"#\"0")); orderStyle.setAlignment(HorizontalAlignment.LEFT);
        Font titleFont = workbook.createFont(); titleFont.setFontName("Calibri"); titleFont.setFontHeightInPoints((short)14); titleFont.setBold(true); titleFont.setColor(IndexedColors.WHITE.getIndex());
        CellStyle titleStyle = workbook.createCellStyle(); titleStyle.setFont(titleFont); titleStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex()); titleStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND); titleStyle.setVerticalAlignment(VerticalAlignment.CENTER); titleStyle.setIndention((short)1); fill(titleStyle, "1D2B43");
        CellStyle metaStyle = workbook.createCellStyle(); Font metaFont = workbook.createFont(); metaFont.setFontName("Calibri"); metaFont.setFontHeightInPoints((short)11); metaFont.setColor(IndexedColors.GREY_80_PERCENT.getIndex()); metaStyle.setFont(metaFont); metaStyle.setVerticalAlignment(VerticalAlignment.CENTER); metaStyle.setIndention((short)1);
        fill(totalLabelStyle, "EAF0FA"); fill(totalMoneyStyle, "EAF0FA"); fill(totalIntegerStyle, "EAF0FA");
        return new Styles(
                titleStyle, metaStyle, orderStyle, headerStyle, moneyStyle, integerStyle,
                totalLabelStyle, totalMoneyStyle, totalIntegerStyle,
                mutedLabelStyle, mutedMoneyStyle, mutedIntegerStyle
        );
    }

    private record Styles(
            CellStyle titleStyle,
            CellStyle metaStyle,
            CellStyle orderStyle,
            CellStyle headerStyle,
            CellStyle moneyStyle,
            CellStyle integerStyle,
            CellStyle totalLabelStyle,
            CellStyle totalMoneyStyle,
            CellStyle totalIntegerStyle,
            CellStyle mutedLabelStyle,
            CellStyle mutedMoneyStyle,
            CellStyle mutedIntegerStyle
    ) {}

    private static final class StatusAccumulator {
        long count = 0;
        int units = 0;
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;

        void add(int itemUnits, BigDecimal sub, BigDecimal disc, BigDecimal tot) {
            count++;
            units += itemUnits;
            subtotal = subtotal.add(sub != null ? sub : BigDecimal.ZERO);
            discount = discount.add(disc != null ? disc : BigDecimal.ZERO);
            total = total.add(tot != null ? tot : BigDecimal.ZERO);
        }
    }
}
