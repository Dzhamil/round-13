import { expect, test } from "@playwright/test";
import { authAs } from "../tests/e2e/support/auth";
import { installMockApi } from "../tests/e2e/support/mockApi";
import type { CreateTraining, TrainingDetail } from "../src/pages/schedule2/schedule2.api";

test("trainer adds pupils and creates a weekly training with attendance in its table", async ({ page }, info) => {
    if ((page.viewportSize()?.width ?? 0) < 600) await page.setViewportSize({ width: 320, height: 720 });
    await page.clock.setFixedTime(new Date("2026-11-18T10:00:00+03:00"));
    await authAs(page, "coach");
    await installMockApi(page, { role: "coach", meOverrides: { trainer: true } });
    await page.route("**/api/trainer/access-requests", route => route.fulfill({ json: [] }));
    await page.route("**/api/schedule2/trainings?*", route => route.fulfill({ json: [] }));
    const people = [
        { id: "a", name: "Анна Волкова", linked: false },
        { id: "b", name: "Иван Петров", linked: false },
        { id: "c", name: "Полина Орлова", linked: false },
        { id: "d", name: "+79991234567 boxer", linked: false },
    ];
    await page.route("**/api/trainer/students/schedule-roster", async route => {
        if (route.request().method() === "POST") {
            const { studentIds } = route.request().postDataJSON();
            expect(studentIds).toHaveLength(1);
            people.find(person => person.id === studentIds[0])!.linked = true;
        }
        await route.fulfill({ json: people });
    });
    let creation: CreateTraining | undefined;
    let detail: TrainingDetail;
    await page.route("**/api/schedule2/trainings", async route => {
        const value: CreateTraining = route.request().postDataJSON();
        if (!creation) {
            creation = value;
            await route.fulfill({ status: 502 });
            return;
        }
        expect(value).toEqual(creation);
        detail = {
            training: {
                id: "training-1", title: value.title, type: value.type, trainerName: "Тренер", location: null,
                timezone: "Europe/Moscow", startTime: value.start + ":00+03:00", endTime: "2026-11-23T19:00:00+03:00",
                version: 1, participantsCount: 2, pricePerPersonKopecks: value.pricePerPersonKopecks,
                attendanceSheetSyncStatus: "NEW", attendanceSheetSyncedAt: null, attendanceSheetSyncAttemptedAt: null,
                sheetProjectionPending: true,
            },
            participants: people.filter(person => value.studentIds.includes(person.id)).map(person => ({
                participationId: person.id, studentId: person.id, studentName: person.name,
                attendanceStatus: "ABSENT", paid: false, comment: null, version: 0,
            })),
        };
        await route.fulfill({ json: detail });
    });
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    const add = page.getByRole("button", { name: "Мои ученики", exact: true });
    const create = page.getByRole("button", { name: "Создать тренировку", exact: true });
    await expect(add).toBeVisible();
    const addBox = await add.boundingBox();
    const createBox = await create.boundingBox();
    expect(addBox!.y).toBe(createBox!.y);
    expect(addBox!.x + addBox!.width).toBeLessThanOrEqual(createBox!.x);
    await add.click();
    await page.getByRole("tab", { name: "Добавить", exact: true }).click();
    const search = page.getByRole("searchbox", { name: "Поиск по имени, телефону или нику" });
    await expect(search).toBeVisible();
    for (const query of ["+7 (999) 123-45-67", "8 (999) 123-45-67", "9991234567", "123-45-67", "BOXER"]) {
        await search.fill(query);
        await expect(page.getByRole("checkbox")).toHaveCount(1);
        await expect(page.getByRole("checkbox", { name: "+79991234567 boxer", exact: true })).toBeVisible();
    }
    await search.fill("");
    await page.screenshot({ path: info.outputPath("roster-add.png"), fullPage: true });
    await search.fill("Анна");
    await page.getByRole("checkbox", { name: "Анна Волкова" }).check();
    await expect(page.getByRole("checkbox", { name: "Анна Волкова" })).toBeEnabled();
    await search.fill("");
    await page.getByRole("checkbox", { name: "Иван Петров" }).check();
    await expect(page.getByRole("checkbox", { name: "Иван Петров" })).toBeEnabled();
    await page.getByRole("tab", { name: "Мои ученики", exact: true }).click();
    await expect(page.getByRole("listitem")).toHaveText(["Анна Волкова", "Иван Петров"]);
    await page.screenshot({ path: info.outputPath("roster-mine.png"), fullPage: true });
    await page.getByRole("button", { name: "Назад", exact: true }).click();

    await create.click();
    await page.getByRole("button", { name: "Да, групповая" }).click();
    await page.getByRole("button", { name: "Понедельник" }).click();
    await page.getByRole("button", { name: "Далее" }).click();
    await page.getByRole("button", { name: "Да, каждую неделю" }).click();
    await expect(page.getByRole("heading", {name:"Параметры тренировки"})).toBeVisible();
    await page.getByLabel("Стоимость за человека, ₽").fill("900,50");
    await page.getByRole("button", { name: "Далее" }).click();
    for (const name of ["Анна Волкова", "Иван Петров"]) {
        await page.getByRole("button", { name: "Добавить ученика" }).click();
        await expect(page.getByRole("button", { name: "Полина Орлова" })).toHaveCount(0);
        await page.getByRole("button", { name }).click();
    }
    await page.getByRole("button", { name: "Готово" }).click();
    await page.getByRole("button", { name: "Повторить" }).click();
    await expect(page.getByText("900,50 ₽ за человека")).toBeVisible();
    expect(creation).toMatchObject({ type: "GROUP", start: "2026-11-23T18:00", repeatWeekly: true,
        durationMinutes: 60, pricePerPersonKopecks: 90050, studentIds: ["a", "b"] });
    await expect(page.getByRole("status")).toHaveCount(0);
    await expect(page.getByRole("table")).toBeVisible();
    await expect(page.getByRole("columnheader")).toHaveText(["Ученик", "Оплатил", "Посетил"]);
    await expect(page.getByRole("table").getByRole("checkbox")).toHaveCount(6);
    await expect(page.getByRole("button", { name: "Сохранить", exact: true })).toBeEnabled();
    await expect(page.getByRole("table").getByRole("textbox")).toHaveCount(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("training-detail.png"), fullPage: true });
});
