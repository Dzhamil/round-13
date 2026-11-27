import { expect, test, type Page } from "@playwright/test";
import type { RegistrationView } from "../src/shared/api/registration.api";
import { completedProfileIdentityFixture } from "../tests/fixtures/profileIdentity";

const tokens = { accessToken: "approved-account-access", refreshToken: "approved-account-refresh" };
const capability = "pending-registration-capability";
const fullName = "Иванов Иван Иванович";
const me = { id: "student", ...completedProfileIdentityFixture, phone: "+79991234567",
    role: "ATHLETE", trainer: false, status: "ACTIVE", profileCompleted: true, profileVerificationRequired: false };
const initialView = (): RegistrationView => ({ status: "OPEN", expiresAt: "2099-01-01T00:00:00Z", trainerDecisions: [] });

async function openAuth(page: Page) {
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
}

async function startRegistration(page: Page) {
    await openAuth(page);
    await page.getByRole("button", { name: "Зарегистрироваться", exact: true }).click();
    await page.getByLabel("Фамилия", { exact: true }).fill("Иванов");
    await page.getByLabel("Имя", { exact: true }).fill("Иван");
    await page.getByLabel("Отчество", { exact: true }).fill("Иванович");
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByLabel("Пароль", { exact: true }).fill("Registration-123");
    await page.getByLabel("Подтвердите пароль", { exact: true }).fill("Registration-123");
    await page.getByRole("button", { name: "Зарегистрироваться", exact: true }).click();
}

test("registration waits for trainer approval, SMS is informational, then ordinary login works", async ({ page }) => {
    let view = initialView();
    let smsCalls = 0;
    await page.route(url => url.pathname.startsWith("/api/"), async route => {
        const path = new URL(route.request().url()).pathname;
        if (path.includes("/sms")) smsCalls++;
        if (path === "/api/auth/registration" && route.request().method() === "POST") {
            expect(route.request().postDataJSON()).toMatchObject({
                phone: "+79991234567", password: "Registration-123", surname: "Иванов",
            });
            return route.fulfill({ json: { capability, view } });
        }
        if (path === "/api/auth/registration") return route.fulfill({ json: view });
        if (path === "/api/auth/registration/trainers") return route.fulfill({ json: [
            { id: "coach-1", name: "Первый Тренер", rejected: false },
        ] });
        if (path === "/api/auth/registration/trainer") {
            expect(route.request().headers()["x-registration-token"]).toBe(capability);
            view = { ...view, trainerDecisions: [{ trainerId: "coach-1", status: "PENDING" }] };
            return route.fulfill({ json: view });
        }
        if (path === "/api/auth/login") return route.fulfill({ json: tokens });
        if (path === "/api/account/me") return route.fulfill({ json: me });
        return route.fulfill({ json: [] });
    });
    await startRegistration(page);
    await expect(page.getByRole("heading", { name: "Подтверждение аккаунта" })).toBeVisible();
    let alertMessage = "";
    page.once("dialog", async dialog => { alertMessage = dialog.message(); await dialog.accept(); });
    await page.getByRole("button", { name: "По SMS" }).click();
    expect(alertMessage).toBe("Данная функция будет реализована позже.");
    expect(smsCalls).toBe(0);
    await page.getByRole("button", { name: "Через тренера" }).click();
    await page.getByRole("radio", { name: "Первый Тренер" }).check();
    await page.getByRole("button", { name: "OK", exact: true }).click();
    await expect(page.getByText("Ожидаем подтверждения тренера", { exact: true })).toBeVisible();
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
    expect(await page.evaluate(() => sessionStorage.getItem("registrationSession"))).not.toContain("Registration-123");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    view = { ...view, status: "COMPLETED" };
    await page.getByRole("button", { name: "Проверить статус" }).click();
    await expect(page.getByText("Аккаунт подтверждён", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: "Войти", exact: true }).click();
    await expect(page).toHaveURL(/\/$/);
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBe(tokens.accessToken);
});

test("phone and password resume a rejected request and allow another trainer", async ({ page }) => {
    let view: RegistrationView = { ...initialView(), trainerDecisions: [{ trainerId: "coach-1", status: "REJECTED" }] };
    await page.route(/\/api\/auth\//, route => {
        const path = new URL(route.request().url()).pathname;
        if (path === "/api/auth/entry") return route.fulfill({ json: { step: "PASSWORD" } });
        if (path === "/api/auth/login") return route.fulfill({ json: { registration: { capability, view } } });
        if (path === "/api/auth/registration/trainers") return route.fulfill({ json: [
            { id: "coach-1", name: "Первый Тренер", rejected: true },
            { id: "coach-2", name: "Второй Тренер", rejected: false },
        ] });
        if (path === "/api/auth/registration/trainer") {
            expect(route.request().postDataJSON()).toEqual({ trainerId: "coach-2" });
            view = { ...view, trainerDecisions: [...view.trainerDecisions, { trainerId: "coach-2", status: "PENDING" }] };
        }
        return route.fulfill({ json: view });
    });
    await openAuth(page);
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await page.getByLabel("Пароль", { exact: true }).fill("Registration-123");
    await page.getByRole("button", { name: "Войти", exact: true }).click();
    await expect(page.getByText("Тренер отклонил заявку. Выберите другого тренера.")).toBeVisible();
    await expect(page.getByRole("radio", { name: /Первый Тренер/ })).toBeDisabled();
    await page.getByRole("radio", { name: "Второй Тренер" }).check();
    await page.getByRole("button", { name: "OK", exact: true }).click();
    await expect(page.getByText("Ожидаем подтверждения тренера", { exact: true })).toBeVisible();
    await page.reload();
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await expect(page.getByText("Ожидаем подтверждения тренера", { exact: true })).toBeVisible();
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
});

for (const approve of [true, false]) {
    test(`trainer ${approve ? "approves" : "rejects"} a registration from My students`, async ({ page }, info) => {
        let waiting = true;
        let linked = false;
        await page.addInitScript(() => {
            localStorage.setItem("accessToken", "trainer-access");
            localStorage.setItem("refreshToken", "trainer-refresh");
        });
        await page.route(url => url.pathname.startsWith("/api/"), route => {
            const path = new URL(route.request().url()).pathname;
            if (path === "/api/account/me") return route.fulfill({ json: { ...me, id: "coach", role: "COACH", trainer: true } });
            if (path === "/api/trainer/access-requests/request-1/review") {
                expect(route.request().postDataJSON()).toEqual({ approve });
                waiting = false; linked = approve;
                return route.fulfill({ status: 200 });
            }
            if (path === "/api/trainer/access-requests") return route.fulfill({ json: waiting ? [
                { id: "request-1", surname: "Иванов", firstName: "Иван", patronymic: "Иванович", phone: "+79991234567" },
            ] : [] });
            if (path === "/api/trainer/students/schedule-roster") return route.fulfill({ json: linked ? [
                { id: "student", name: fullName, linked: true },
            ] : [] });
            return route.fulfill({ json: [] });
        });
        await page.goto("/schedule-2");
        await page.getByRole("button", { name: "Пропустить заставку" }).click();
        await expect(page.getByRole("heading", { name: "Тренерская", exact: true })).toBeVisible();
        await page.getByRole("button", { name: /Мои ученики/ }).click();
        const requests = page.getByRole("list", { name: "Заявки на подтверждение" });
        await requests.getByRole("button", { name: new RegExp(fullName) }).click();
        await expect(page.getByRole("dialog")).toContainText("+79991234567");
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        await page.screenshot({ path: info.outputPath("trainer-review.png") });
        await page.getByRole("button", { name: approve ? "Да, подтвердить" : "Нет, отклонить", exact: true }).click();
        await expect(page.getByRole("dialog")).toHaveCount(0);
        await expect(requests).toHaveCount(0);
        if (approve) await expect(page.getByRole("list", { name: "Подтверждённые ученики" })).toContainText(fullName);
        else await expect(page.getByText("Учеников пока нет", { exact: true })).toBeVisible();
    });
}
