import { expect, test, type Page } from "@playwright/test";
import { weekdays, weekdayOf, todayInClub } from "../src/pages/schedule2/trainingCreation";

// Requires a local backend with an isolated database and web-local-fixture.sql.
test.skip(process.env.ROUND13_REAL_FLOW !== "1", "Explicit isolated-backend run required");
const password = "Local-flow-123";

async function openAuth(page: Page) {
    await page.goto("/auth");
    const skip = page.getByRole("button", { name: "Пропустить заставку" });
    await skip.click();
    await expect(page.getByLabel("Телефон", { exact: true })).toBeVisible();
}

async function signIn(page: Page, phone: string) {
    await openAuth(page);
    await page.getByLabel("Телефон", { exact: true }).fill(phone);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await page.getByLabel("Пароль", { exact: true }).fill(password);
    if (await page.getByLabel("Подтвердите пароль", { exact: true }).count()) {
        await page.getByLabel("Подтвердите пароль", { exact: true }).fill(password);
        await page.getByRole("button", { name: "Сохранить и войти", exact: true }).click();
    } else await page.getByRole("button", { name: "Войти", exact: true }).click();
    await expect(page).toHaveURL(/\/$/);
}

test("real web entry, trainer approval, offline student, attendance and student calendar", async ({ page, browser, baseURL }, info) => {
    test.setTimeout(90_000);
    const mobile = info.project.name.includes("mobile");
    const trainerPhone = mobile ? "+79990000981" : "+79990000982";
    const trainerName = mobile ? "Local Trainer 81" : "Local Trainer 82";
    const suffix = String(Date.now()).slice(-6) + (mobile ? "1" : "2");
    const studentPhone = "+7998" + suffix;
    const offlinePhone = "+7997" + suffix;
    const studentName = "Ivanov Student " + suffix;
    const offlineName = "Petrov Offline " + suffix;
    const title = "Web flow " + suffix;
    const failures: string[] = [];
    page.on("pageerror", error => failures.push(error.message));

    await signIn(page, trainerPhone);
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await expect(page.getByRole("heading", { name: "Тренерская", exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /^Заявки/ })).toHaveCount(0);

    const pupilContext = await browser.newContext({ baseURL, viewport: page.viewportSize()! });
    const pupil = await pupilContext.newPage();
    try {
        await openAuth(pupil);
        await pupil.getByLabel("Телефон", { exact: true }).fill(studentPhone);
        await pupil.getByRole("button", { name: "Продолжить", exact: true }).click();
        await pupil.getByLabel("Фамилия", { exact: true }).fill("Ivanov");
        await pupil.getByLabel("Имя", { exact: true }).fill("Student");
        await pupil.getByLabel("Отчество", { exact: true }).fill(suffix);
        await pupil.getByLabel("Пароль", { exact: true }).fill(password);
        await pupil.getByLabel("Подтвердите пароль", { exact: true }).fill(password);
        await pupil.getByRole("button", { name: "Зарегистрироваться", exact: true }).click();
        await pupil.getByRole("button", { name: "Через тренера", exact: true }).click();
        await pupil.getByRole("radio", { name: trainerName, exact: true }).check();
        await pupil.getByRole("button", { name: "OK", exact: true }).click();
        await expect(pupil.getByText("Ожидаем подтверждения тренера", { exact: true })).toBeVisible();

        await page.getByRole("button", { name: /Мои ученики/ }).click();
        await page.getByRole("list", { name: "Заявки на подтверждение" })
            .getByRole("button", { name: new RegExp(studentName) }).click();
        await expect(page.getByRole("dialog")).toContainText(studentPhone);
        await page.getByRole("button", { name: "Да, подтвердить", exact: true }).click();
        await expect(page.getByRole("list", { name: "Подтверждённые ученики" })).toContainText(studentName);
        await pupil.getByRole("button", { name: "Проверить статус", exact: true }).click();
        await pupil.getByRole("button", { name: "Войти", exact: true }).click();
        await expect(pupil).toHaveURL(/\/$/);

        await page.getByRole("tab", { name: "Добавить", exact: true }).click();
        await page.getByRole("button", { name: "Создать ученика", exact: true }).click();
        const form = page.getByRole("dialog");
        await form.getByLabel("Фамилия", { exact: true }).fill("Petrov");
        await form.getByLabel("Имя", { exact: true }).fill("Offline");
        await form.getByLabel("Отчество", { exact: true }).fill(suffix);
        await form.getByLabel("Телефон", { exact: true }).fill(offlinePhone);
        await page.screenshot({ path: info.outputPath("create-student.png") });
        await form.getByRole("button", { name: "Создать", exact: true }).click();
        await expect(form).toHaveCount(0);
        await expect(page.getByRole("list", { name: "Подтверждённые ученики" })).toContainText(offlineName);
        await page.getByRole("button", { name: "Назад", exact: true }).click();
        await page.getByRole("button", { name: "Создать тренировку", exact: true }).click();
        await page.getByRole("button", { name: "Да, групповая", exact: true }).click();
        await page.getByRole("button", { name: weekdays[weekdayOf(todayInClub())], exact: true }).click();
        await page.getByLabel("Время (МСК)", { exact: true }).fill("23:00");
        await page.getByRole("button", { name: "Далее", exact: true }).click();
        await page.getByRole("button", { name: "Нет, один раз", exact: true }).click();
        const date = await page.getByLabel("Дата тренировки", { exact: true }).inputValue();
        await page.getByRole("button", { name: "Далее", exact: true }).click();
        await page.getByLabel("Название", { exact: true }).fill(title);
        await page.getByLabel("Стоимость за человека, ₽", { exact: true }).fill("500");
        await page.getByRole("button", { name: "Далее", exact: true }).click();
        for (const name of [studentName, offlineName]) {
            await page.getByRole("button", { name: "+ Добавить ученика", exact: true }).click();
            await page.getByRole("button", { name, exact: true }).click();
        }
        await page.getByRole("button", { name: "Готово", exact: true }).click();
        await expect(page.getByRole("heading", { name: title, exact: true })).toBeVisible();
        const table = page.getByRole("table");
        await expect(table).toContainText(studentName);
        await expect(table).toContainText(offlineName);
        await expect(table.getByRole("checkbox")).toHaveCount(6);
        await expect(table.getByRole("columnheader", { name: "Посетил" })).toBeVisible();
        await page.getByRole("checkbox", { name: "Посетил: все", exact: true }).check();
        await page.getByRole("checkbox", { name: "Оплатил: все", exact: true }).check();
        await page.getByRole("button", { name: "Сохранить", exact: true }).click();
        await expect(page.getByText("Изменения сохранены", { exact: true })).toBeVisible();
        await expect(page.getByRole("checkbox", { name: "Оплатил: " + studentName, exact: true })).toBeChecked();
        await page.getByRole("button", { name: "Назад", exact: true }).click();
        await page.getByRole("button", { name: new RegExp(title) }).click();
        await expect(page.getByRole("checkbox", { name: "Посетил: " + studentName, exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: " + studentName, exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Посетил: " + offlineName, exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: " + offlineName, exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Посетил: все", exact: true })).toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: все", exact: true })).toBeChecked();
        await page.getByRole("checkbox", { name: "Посетил: все", exact: true }).uncheck();
        await page.getByRole("checkbox", { name: "Оплатил: все", exact: true }).uncheck();
        await page.getByRole("button", { name: "Сохранить", exact: true }).click();
        await expect(page.getByText("Изменения сохранены", { exact: true })).toBeVisible();
        await page.getByRole("button", { name: "Назад", exact: true }).click();
        await page.getByRole("button", { name: new RegExp(title) }).click();
        await expect(page.getByRole("checkbox", { name: "Посетил: " + studentName, exact: true })).not.toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: " + studentName, exact: true })).not.toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Посетил: " + offlineName, exact: true })).not.toBeChecked();
        await expect(page.getByRole("checkbox", { name: "Оплатил: " + offlineName, exact: true })).not.toBeChecked();
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        await page.screenshot({ path: info.outputPath("training-table.png") });

        await pupil.goto("/schedule-2");
        await pupil.getByRole("button", { name: "Пропустить заставку" }).click();
        await expect(pupil.getByRole("heading", { name: "Расписание", exact: true })).toBeVisible();
        await pupil.locator('input[type="date"]').fill(date);
        await expect(pupil.getByRole("article")).toContainText(title);
        await expect(pupil.getByRole("button", { name: "Создать тренировку" })).toHaveCount(0);
        await pupil.screenshot({ path: info.outputPath("student-calendar.png") });
        expect(failures).toEqual([]);
    } finally { await pupilContext.close(); }
});
