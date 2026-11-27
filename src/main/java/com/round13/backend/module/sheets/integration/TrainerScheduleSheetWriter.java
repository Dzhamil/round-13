package com.round13.backend.module.sheets.integration;

import com.google.api.services.sheets.v4.model.*;
import com.round13.backend.module.sheets.service.TrainerScheduleSheetPlan;

import java.util.*;
import java.util.stream.Collectors;

public final class TrainerScheduleSheetWriter {
    private static final String CELL_FIELDS = "userEnteredValue,userEnteredFormat,note,dataValidation,textFormatRuns";

    private TrainerScheduleSheetWriter() {}

    public static void write(GoogleSheetsClient client, SheetProperties sheet, String spreadsheet,
                             TrainerScheduleSheetPlan plan) {
        client.batchUpdate(requests(sheet, spreadsheet, plan));
    }

    static List<Request> requests(SheetProperties sheet, String spreadsheet, TrainerScheduleSheetPlan plan) {
        int id = sheet.getSheetId();
        var previous = sheet.getGridProperties();
        int height = Math.max(previous.getRowCount(), plan.rows().size());
        int width = Math.max(previous.getColumnCount(), plan.rows().stream().mapToInt(List::size).max().orElse(1));
        var grid = new GridProperties().setRowCount(height).setColumnCount(width).setFrozenRowCount(0).setFrozenColumnCount(0);
        List<Request> result = new ArrayList<>();
        result.add(new Request().setUpdateSheetProperties(new UpdateSheetPropertiesRequest()
                .setProperties(new SheetProperties().setSheetId(id).setGridProperties(grid))
                .setFields("gridProperties(rowCount,columnCount,frozenRowCount,frozenColumnCount)")));
        var whole = range(id, 0, height, 0, width);
        result.add(new Request().setUnmergeCells(new UnmergeCellsRequest().setRange(whole)));
        Map<Integer, Integer> links = plan.links().stream().collect(Collectors.toMap(
                TrainerScheduleSheetPlan.Link::catalogueRow, TrainerScheduleSheetPlan.Link::detailRow));
        Set<Integer> headers = new HashSet<>(List.of(0, 2));
        Set<Integer> shaded = new HashSet<>(List.of(0, 2));
        for (var block : plan.blocks()) {
            for (int row = block.firstRow(); row <= block.dateRow() + 1; row++) headers.add(row);
            shaded.addAll(List.of(block.firstRow(), block.dateRow(), block.dateRow() + 1));
        }
        List<RowData> rows = new ArrayList<>();
        for (int row = 0; row < plan.rows().size(); row++) {
            var values = plan.rows().get(row);
            List<CellData> cells = new ArrayList<>();
            for (int column = 0; column < values.size(); column++) {
                var cell = cell(values.get(column), headers.contains(row) && column > 0, shaded.contains(row) && column > 0);
                Integer detail = column == 5 ? links.get(row) : null;
                if (detail != null) cell.setTextFormatRuns(List.of(new TextFormatRun().setStartIndex(0)
                        .setFormat(new TextFormat().setLink(new Link().setUri("https://docs.google.com/spreadsheets/d/"
                                + spreadsheet + "/edit#gid=" + id + "&range=B" + (detail + 1))))));
                cells.add(cell);
            }
            rows.add(new RowData().setValues(cells));
        }
        result.add(new Request().setUpdateCells(new UpdateCellsRequest().setRange(whole).setRows(rows).setFields(CELL_FIELDS)));
        result.add(merge(range(id, 0, 1, 1, 7)));
        result.add(border(range(id, 2, 3 + plan.links().size(), 1, 7)));
        for (var block : plan.blocks()) {
            result.add(border(range(id, block.firstRow(), block.endRow(), 1, block.endColumn())));
            result.add(merge(range(id, block.firstRow(), block.firstRow() + 1, 1, block.endColumn())));
            for (int row = block.firstRow() + 1; row < block.dateRow(); row++) {
                result.add(merge(range(id, row, row + 1, 1, 3)));
                result.add(merge(range(id, row, row + 1, 3, block.endColumn())));
            }
            for (int column = 3; column < block.endColumn(); column += 2) {
                result.add(merge(range(id, block.dateRow(), block.dateRow() + 1, column, column + 2)));
            }
        }
        result.add(columnWidth(id, 0, 1, 24));
        result.add(columnWidth(id, 1, 2, 100));
        result.add(columnWidth(id, 2, 3, 240));
        int usedColumns = plan.rows().stream().mapToInt(List::size).max().orElse(7);
        result.add(columnWidth(id, 3, usedColumns, 120));
        result.add(new Request().setAutoResizeDimensions(new AutoResizeDimensionsRequest().setDimensions(
                new DimensionRange().setSheetId(id).setDimension("ROWS").setStartIndex(0).setEndIndex(plan.rows().size()))));
        return List.copyOf(result);
    }

    private static CellData cell(Object value, boolean header, boolean shaded) {
        var data = new CellData();
        if (value instanceof Boolean flag) {
            data.setUserEnteredValue(new ExtendedValue().setBoolValue(flag));
            data.setDataValidation(new DataValidationRule().setCondition(new BooleanCondition().setType("BOOLEAN")).setStrict(true));
        } else if (value instanceof Number amount) {
            data.setUserEnteredValue(new ExtendedValue().setNumberValue(amount.doubleValue()));
        } else if (!value.equals("")) {
            data.setUserEnteredValue(new ExtendedValue().setStringValue(value.toString()));
        }
        data.setUserEnteredFormat(new CellFormat().setWrapStrategy("WRAP").setVerticalAlignment("MIDDLE"));
        if (header) data.getUserEnteredFormat().setTextFormat(new TextFormat().setBold(true));
        if (shaded) data.getUserEnteredFormat().setBackgroundColor(rgb(233, 236, 239));
        return data;
    }

    private static Request merge(GridRange range) {
        return new Request().setMergeCells(new MergeCellsRequest().setMergeType("MERGE_ALL").setRange(range));
    }

    private static Request columnWidth(int sheet, int start, int end, int pixels) {
        return new Request().setUpdateDimensionProperties(new UpdateDimensionPropertiesRequest()
                .setRange(new DimensionRange().setSheetId(sheet).setDimension("COLUMNS").setStartIndex(start).setEndIndex(end))
                .setProperties(new DimensionProperties().setPixelSize(pixels)).setFields("pixelSize"));
    }

    private static GridRange range(int sheet, int startRow, int endRow, int startColumn, int endColumn) {
        return new GridRange().setSheetId(sheet).setStartRowIndex(startRow).setEndRowIndex(endRow)
                .setStartColumnIndex(startColumn).setEndColumnIndex(endColumn);
    }

    private static Request border(GridRange range) {
        var line = new Border().setStyle("SOLID_MEDIUM").setColor(rgb(95, 99, 104));
        var inner = new Border().setStyle("SOLID").setColor(rgb(154, 160, 166));
        return new Request().setUpdateBorders(new UpdateBordersRequest().setRange(range)
                .setTop(line).setBottom(line).setLeft(line).setRight(line)
                .setInnerHorizontal(inner).setInnerVertical(inner));
    }

    private static Color rgb(int red, int green, int blue) {
        return new Color().setRed(red / 255f).setGreen(green / 255f).setBlue(blue / 255f);
    }
}
