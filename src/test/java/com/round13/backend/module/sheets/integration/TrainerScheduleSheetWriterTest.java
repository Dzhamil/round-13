package com.round13.backend.module.sheets.integration;

import com.google.api.services.sheets.v4.model.GridProperties;
import com.google.api.services.sheets.v4.model.SheetProperties;
import com.round13.backend.module.sheets.service.TrainerScheduleSheetPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrainerScheduleSheetWriterTest {
    @Test
    void replacesOnlyTargetGridAndWritesLinkedCheckboxTableInOneBatch() {
        var plan = new TrainerScheduleSheetPlan(List.of(
                List.of("", "Расписание тренера: Trainer"), List.of(),
                List.of("", "ID", "Тип", "Название", "Длительность", "Детали", "Стоимость"),
                List.of("", 1, "Групповая", "=Plain text", 60, "Открыть тренировку 1", 900.5),
                List.of(), List.of(), List.of("", "Тренировка ID 1"),
                List.of("", "Тренер", "", "Trainer"),
                List.of("", "Вид тренировки", "", "Групповая"),
                List.of("", "№", "Ученик", "18.11.2026 18:00", ""),
                List.of("", "", "", "Оплатил", "Посетил"), List.of("", 1, "Ученик", true, false)),
                List.of(new TrainerScheduleSheetPlan.Link(3, 6)),
                List.of(new TrainerScheduleSheetPlan.Block(6, 9, 12, 5)));
        var sheet = new SheetProperties().setSheetId(72).setGridProperties(new GridProperties().setRowCount(20).setColumnCount(5));
        var requests = TrainerScheduleSheetWriter.requests(sheet, "test-book", plan);
        var update = requests.get(2).getUpdateCells();
        assertThat(update.getRange().getSheetId()).isEqualTo(72);
        assertThat(update.getRange().getEndRowIndex()).isEqualTo(20);
        assertThat(update.getRange().getEndColumnIndex()).isEqualTo(7);
        assertThat(update.getRows().get(3).getValues().get(3).getUserEnteredValue().getStringValue()).isEqualTo("=Plain text");
        assertThat(update.getRows().get(3).getValues().get(5).getTextFormatRuns().getFirst().getFormat().getLink().getUri())
                .endsWith("#gid=72&range=B7");
        var checked = update.getRows().get(11).getValues().get(3);
        assertThat(checked.getUserEnteredValue().getBoolValue()).isTrue();
        assertThat(checked.getDataValidation().getCondition().getType()).isEqualTo("BOOLEAN");
        for (int row : List.of(0, 2, 6, 9, 10)) {
            var background = update.getRows().get(row).getValues().get(1).getUserEnteredFormat().getBackgroundColor();
            assertThat(background.getRed()).isEqualTo(233 / 255f);
            assertThat(background.getGreen()).isEqualTo(236 / 255f);
            assertThat(background.getBlue()).isEqualTo(239 / 255f);
        }
        assertThat(checked.getUserEnteredFormat().getBackgroundColor()).isNull();
        assertThat(update.getRows().get(7).getValues().get(1).getUserEnteredFormat().getBackgroundColor()).isNull();
        assertThat(requests.stream().filter(r -> r.getUpdateBorders() != null).map(r -> r.getUpdateBorders()))
                .hasSize(2).allSatisfy(border -> {
                    assertThat(border.getTop().getStyle()).isEqualTo("SOLID_MEDIUM");
                    assertThat(border.getTop().getColor().getRed()).isEqualTo(95 / 255f);
                    assertThat(border.getInnerHorizontal().getStyle()).isEqualTo("SOLID");
                    assertThat(border.getInnerVertical().getStyle()).isEqualTo("SOLID");
                    assertThat(border.getInnerVertical().getColor().getRed()).isEqualTo(154 / 255f);
                });
        assertThat(requests.stream().filter(r -> r.getMergeCells() != null).map(r -> r.getMergeCells().getRange()))
                .anySatisfy(range -> {
                    assertThat(range.getStartRowIndex()).isEqualTo(9);
                    assertThat(range.getStartColumnIndex()).isEqualTo(3);
                    assertThat(range.getEndColumnIndex()).isEqualTo(5);
                });
        assertThat(requests.stream().filter(r -> r.getMergeCells() != null).map(r -> r.getMergeCells().getRange()))
                .anySatisfy(range -> {
                    assertThat(range.getStartRowIndex()).isEqualTo(7);
                    assertThat(range.getStartColumnIndex()).isEqualTo(1);
                    assertThat(range.getEndColumnIndex()).isEqualTo(3);
                });
        assertThat(requests.stream().filter(r -> r.getUpdateDimensionProperties() != null)).hasSize(4);
        assertThat(requests.getLast().getAutoResizeDimensions().getDimensions().getEndIndex()).isEqualTo(12);
    }
}
