import { expect, test, type Page } from "@playwright/test";
import { authAs } from "../tests/e2e/support/auth";
import { installMockApi } from "../tests/e2e/support/mockApi";
import type { AttendanceUpdate, TrainingDetail } from "../src/pages/schedule2/schedule2.api";

const attendancePath = "**/api/schedule2/trainings/training-1/attendance";
function fixture(pending = false): TrainingDetail {
    const date = new Date().toISOString().slice(0, 10);
    return {
        training: {
            id: "training-1", title: "Тестовая группа", type: "GROUP", startTime: date + "T18:00:00+03:00",
            endTime: date + "T19:00:00+03:00", timezone: "Europe/Moscow", location: null, trainerName: "Тренер",
            participantsCount: 2, version: 1, pricePerPersonKopecks: 90000, sheetProjectionPending: pending,
            attendanceSheetSyncStatus: pending ? "NOT_SYNCED" : "SYNCED",
            attendanceSheetSyncAttemptedAt: null, attendanceSheetSyncedAt: null,
        },
        participants: [
            { participationId: "a", studentId: "a", studentName: "Анна Волкова", attendanceStatus: "ABSENT", paid: true, comment: "Existing note", version: 1 },
            { participationId: "b", studentId: "b", studentName: "Иван Петров", attendanceStatus: "PRESENT", paid: false, comment: null, version: 1 },
        ],
    };
}

async function openTraining(page: Page, detail: TrainingDetail) {
    await authAs(page, "coach");
    await installMockApi(page, { role: "coach", meOverrides: { trainer: true } });
    await page.route("**/api/trainer/access-requests", route => route.fulfill({ json: [] }));
    await page.route("**/api/schedule2/trainings?*", route => route.fulfill({ json: [detail.training] }));
    await page.route("**/api/schedule2/trainings/training-1", route => route.fulfill({ json: detail }));
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByRole("button", { name: /Тестовая группа/ }).click();
}

for (const pending of [false, true]) {
    test(`training table shows saved payment and attendance checkboxes (pending=${pending})`, async ({ page }) => {
        await openTraining(page, fixture(pending));
        const table = page.getByRole("table");
        await expect(table.getByRole("columnheader")).toHaveText(["Ученик", "Оплатил", "Посетил"]);
        await expect(table.getByRole("checkbox")).toHaveCount(6);
        await expect(page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true })).not.toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Посетил: Иван Петров", exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: Анна Волкова", exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true })).not.toBeChecked();
        await expect(page.getByRole("button", { name: "Сохранить", exact: true })).toBeDisabled();
        if (pending) await expect(page.getByRole("status")).toHaveCount(0);
        else await expect(page.getByRole("status")).toHaveText("Передано в таблицу");
    });
}

test("payment and attendance can be marked and unmarked in one versioned save", async ({ page }, info) => {
    const detail = fixture(true);
    const updates: AttendanceUpdate[] = [];
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        expect(route.request().method()).toBe("PUT");
        const request: AttendanceUpdate = route.request().postDataJSON();
        updates.push(request);
        detail.participants = detail.participants.map(person => ({ ...person,
            attendanceStatus: request.participants.find(item => item.participationId === person.participationId)!.status,
            paid: request.participants.find(item => item.participationId === person.participationId)!.paid,
            version: person.version + 1,
        }));
        return route.fulfill({ json: detail });
    });
    const anna = page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true });
    const ivan = page.getByRole("checkbox", { name: "Посетил: Иван Петров", exact: true });
    await anna.check();
    await ivan.uncheck();
    await page.getByRole("checkbox", { name: "Оплатил: Анна Волкова", exact: true }).uncheck();
    await page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true }).check();
    expect(updates).toHaveLength(0);
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("Изменения сохранены");
    expect(updates).toEqual([{ participants: [
        { participationId: "a", status: "PRESENT", paid: false, comment: "Existing note", version: 1 },
        { participationId: "b", status: "ABSENT", paid: true, comment: null, version: 1 },
    ] }]);
    await expect(anna).toBeChecked();
    await expect(ivan).not.toBeChecked();
    await expect(page.getByRole("button", { name: "Сохранить", exact: true })).toBeDisabled();
    await expect(page.getByRole("checkbox", { name: "Оплатил: Анна Волкова", exact: true })).not.toBeChecked();
    await expect(page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true })).toBeChecked();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("attendance-saved.png"), fullPage: true });
    await anna.uncheck();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("Изменения сохранены");
    expect(updates[1].participants[0]).toEqual({ participationId: "a", status: "ABSENT", paid: false, comment: "Existing note", version: 2 });
});

test("a payment-only change saves without changing attendance", async ({ page }) => {
    const detail = fixture(true);
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        const request: AttendanceUpdate = route.request().postDataJSON();
        expect(request.participants.map(person => person.status)).toEqual(["ABSENT", "PRESENT"]);
        expect(request.participants.map(person => person.paid)).toEqual([true, true]);
        detail.participants[1].paid = true;
        detail.participants.forEach(person => person.version++);
        return route.fulfill({ json: detail });
    });
    await page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true }).check();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByText("Изменения сохранены", { exact: true })).toBeVisible();
    await expect(page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true })).not.toBeChecked();
    await expect(page.getByRole("checkbox", { name: "Посетил: Иван Петров", exact: true })).toBeChecked();
});

test("the All row selects and clears each column independently", async ({ page }, info) => {
    const detail = fixture(true);
    const updates: AttendanceUpdate[] = [];
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        const request: AttendanceUpdate = route.request().postDataJSON();
        updates.push(request);
        detail.participants = detail.participants.map(person => {
            const item = request.participants.find(value => value.participationId === person.participationId)!;
            return { ...person, paid: item.paid, attendanceStatus: item.status, version: person.version + 1 };
        });
        return route.fulfill({ json: detail });
    });
    const allPaid = page.getByRole("checkbox", { name: "Оплатил: все", exact: true });
    const allPresent = page.getByRole("checkbox", { name: "Посетил: все", exact: true });
    expect(await allPaid.evaluate((input: HTMLInputElement) => input.indeterminate)).toBe(true);
    expect(await allPresent.evaluate((input: HTMLInputElement) => input.indeterminate)).toBe(true);
    await allPaid.check();
    await expect(page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true })).toBeChecked();
    await expect(page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true })).not.toBeChecked();
    await page.getByRole("checkbox", { name: "Оплатил: Анна Волкова", exact: true }).uncheck();
    expect(await allPaid.evaluate((input: HTMLInputElement) => input.indeterminate)).toBe(true);
    await allPaid.check();
    await allPaid.uncheck();
    await expect(page.getByRole("checkbox", { name: "Оплатил: Анна Волкова", exact: true })).not.toBeChecked();
    await expect(page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true })).not.toBeChecked();
    await allPaid.check();
    await allPresent.check();
    await expect(page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true })).toBeChecked();
    await allPresent.uncheck();
    await expect(page.getByRole("checkbox", { name: "Посетил: Иван Петров", exact: true })).not.toBeChecked();
    await expect(allPaid).toBeChecked();
    expect(updates).toHaveLength(0);
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByText("Изменения сохранены", { exact: true })).toBeVisible();
    expect(updates[0].participants.map(person => ({ paid: person.paid, status: person.status }))).toEqual([
        { paid: true, status: "ABSENT" }, { paid: true, status: "ABSENT" },
    ]);
    await expect(allPaid).toBeChecked();
    await expect(allPresent).not.toBeChecked();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("all-row-saved.png"), fullPage: true });
});

test("large marks fill their cells and toggle from the edges", async ({ page }, info) => {
    await openTraining(page, fixture(true));
    const table = page.getByRole("table");
    for (const checkbox of await table.getByRole("checkbox").all()) {
        const size = await checkbox.evaluate(input => ({
            width: input.getBoundingClientRect().width,
            height: input.getBoundingClientRect().height,
            cellWidth: input.closest("td")!.getBoundingClientRect().width,
        }));
        expect(size.height).toBeGreaterThanOrEqual(56);
        expect(size.width).toBeGreaterThanOrEqual(size.cellWidth * .85);
    }
    const paid = page.getByRole("checkbox", { name: "Оплатил: Иван Петров", exact: true });
    const present = page.getByRole("checkbox", { name: "Посетил: Иван Петров", exact: true });
    const unpaid = await paid.evaluate(input => {
        const style = getComputedStyle(input);
        return { background: style.backgroundColor, border: style.borderTopColor };
    });
    expect(unpaid).toEqual({ background: "rgba(0, 0, 0, 0)", border: "rgb(239, 119, 119)" });
    await page.screenshot({ path: info.outputPath("unpaid-outline.png"), fullPage: true });
    await paid.click({ position: { x: 4, y: 4 } });
    await expect(paid).toBeChecked();
    expect(await paid.evaluate(input => getComputedStyle(input).backgroundColor)).toBe("rgb(38, 123, 71)");
    await expect(present).toBeChecked();
    const presentSize = await present.boundingBox();
    await present.click({ position: { x: presentSize!.width - 4, y: presentSize!.height - 4 } });
    await expect(present).not.toBeChecked();
    await expect(paid).toBeChecked();
    await present.press("Space");
    await expect(present).toBeChecked();
    const allPresent = page.getByRole("checkbox", { name: "Посетил: все", exact: true });
    await allPresent.click({ position: { x: 4, y: 4 } });
    await expect(page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true })).toBeChecked();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("large-marks.png"), fullPage: true });
});

test("one header back arrow returns through trainer screens before leaving the room", async ({ page }) => {
    await openTraining(page, fixture(true));
    await page.route("**/api/trainer/students/schedule-roster", route => route.fulfill({ json: [] }));
    const back = page.getByRole("button", { name: "Назад", exact: true });
    await expect(page.getByRole("button", { name: /назад|тренерскую/i })).toHaveCount(1);
    await back.click();
    await expect(page.getByRole("heading", { name: "Тренерская", exact: true })).toBeVisible();
    await page.getByRole("button", { name: "Мои ученики", exact: true }).click();
    await expect(page.getByRole("button", { name: /назад|тренерскую/i })).toHaveCount(1);
    await back.click();
    await page.getByRole("button", { name: "Создать тренировку", exact: true }).click();
    await page.getByRole("button", { name: "Да, групповая", exact: true }).click();
    await expect(page.getByRole("heading", { name: "В какой день недели?", exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /назад|тренерскую/i })).toHaveCount(1);
    await back.click();
    await expect(page.getByRole("heading", { name: "Групповая тренировка?", exact: true })).toBeVisible();
    await back.click();
    await expect(page.getByRole("heading", { name: "Тренерская", exact: true })).toBeVisible();
    await back.click();
    await expect(page).toHaveURL(/\/$/);
});

test("a new training can be confirmed with no students present", async ({ page }) => {
    const detail = fixture(true);
    detail.training.attendanceSheetSyncStatus = "NEW";
    detail.participants.forEach(person => person.attendanceStatus = "ABSENT");
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        const request: AttendanceUpdate = route.request().postDataJSON();
        expect(request.participants.every(person => person.status === "ABSENT")).toBe(true);
        detail.training.attendanceSheetSyncStatus = "NOT_SYNCED";
        detail.participants.forEach(person => person.version++);
        return route.fulfill({ json: detail });
    });
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("Изменения сохранены");
    await expect(page.getByRole("button", { name: "Сохранить", exact: true })).toBeDisabled();
});

test("a failed save preserves the selected checkboxes and allows retry", async ({ page }) => {
    const detail = fixture(true);
    let count = 0;
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        if (++count === 1) return route.fulfill({ status: 500, json: {} });
        detail.participants[0].attendanceStatus = "PRESENT";
        detail.participants.forEach(person => person.version++);
        return route.fulfill({ json: detail });
    });
    const anna = page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true });
    await anna.check();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("alert")).toContainText("Не удалось подтвердить сохранение");
    await expect(anna).toBeChecked();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("Изменения сохранены");
    await expect(page.getByRole("alert")).toHaveCount(0);
});

test("a version conflict requires reload before applying new attendance", async ({ page }) => {
    const detail = fixture(true);
    let count = 0;
    await openTraining(page, detail);
    await page.route(attendancePath, route => {
        if (++count === 1) {
            detail.participants.forEach(person => person.version = 5);
            return route.fulfill({ status: 409, json: {} });
        }
        expect(route.request().postDataJSON().participants[0].version).toBe(5);
        detail.participants[0].attendanceStatus = "PRESENT";
        detail.participants.forEach(person => person.version++);
        return route.fulfill({ json: detail });
    });
    const anna = page.getByRole("checkbox", { name: "Посетил: Анна Волкова", exact: true });
    await anna.check();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("alert")).toContainText("Отметки уже изменены");
    await expect(anna).toBeDisabled();
    await page.getByRole("button", { name: "Обновить данные", exact: true }).click();
    await expect(anna).toBeEnabled();
    await expect(anna).not.toBeChecked();
    await anna.check();
    await page.getByRole("button", { name: "Сохранить", exact: true }).click();
    await expect(page.getByRole("status")).toHaveText("Изменения сохранены");
});
