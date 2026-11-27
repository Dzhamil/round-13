import { expect, test } from "@playwright/test";
import { completedProfileIdentityFixture } from "../tests/fixtures/profileIdentity";

const secret = "ABCD-EFGH-JKLM";
const trainer = { id: "coach-1", name: "Иванов Иван Иванович", rejected: false };

test("requesting recovery grants no access and the trainer password is required to set a new password", async ({ page }, info) => {
    const calls: string[] = [];
    await page.route(url => url.pathname.startsWith("/api/"), route => {
        const path = new URL(route.request().url()).pathname;
        if (path === "/api/auth/password-recovery/trainers") return route.fulfill({ json: [trainer] });
        if (path === "/api/auth/password-recovery") {
            expect(route.request().headers().authorization).toBeUndefined();
            expect(route.request().postDataJSON()).toEqual({ phone: "+79991234567", trainerId: trainer.id });
            calls.push("request");
            return route.fulfill({ status: 202 });
        }
        if (path === "/api/auth/password-recovery/complete") {
            expect(route.request().postDataJSON()).toEqual({
                phone: "+79991234567", temporaryPassword: secret,
                password: "New-password-123", passwordConfirmation: "New-password-123",
            });
            calls.push("complete");
            return route.fulfill({ status: 204 });
        }
        return route.fulfill({ json: [] });
    });
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByRole("button", { name: "Забыл пароль", exact: true }).click();
    await page.getByLabel("Ваш тренер", { exact: true }).selectOption(trainer.id);
    await page.getByRole("button", { name: "Отправить заявку", exact: true }).click();
    await expect(page.getByRole("status")).toContainText("ему отправлена заявка");
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
    await page.getByLabel("Временный пароль", { exact: true }).fill(secret);
    await page.getByLabel("Новый пароль", { exact: true }).fill("New-password-123");
    await page.getByLabel("Повторите новый пароль", { exact: true }).fill("New-password-123");
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("recovery-form.png") });
    await page.getByRole("button", { name: "Сохранить новый пароль", exact: true }).click();
    await expect(page.getByText("Пароль изменён. Войдите с новым паролем.", { exact: true })).toBeVisible();
    await expect(page.getByLabel("Пароль", { exact: true })).toHaveValue("");
    expect(calls).toEqual(["request", "complete"]);
    expect(await page.evaluate(() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } })))
        .not.toContain(secret);
});

test("invalid temporary password keeps the recovery form open", async ({ page }) => {
    await page.route("**/api/auth/password-recovery/trainers", route => route.fulfill({ json: [trainer] }));
    await page.route("**/api/auth/password-recovery/complete", route => route.fulfill({
        status: 400, json: { message: "Временный пароль недействителен или срок его действия истёк" },
    }));
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByRole("button", { name: "Забыл пароль", exact: true }).click();
    await page.getByRole("button", { name: "У меня есть временный пароль", exact: true }).click();
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByLabel("Временный пароль", { exact: true }).fill(secret);
    await page.getByLabel("Новый пароль", { exact: true }).fill("New-password-123");
    await page.getByLabel("Повторите новый пароль", { exact: true }).fill("New-password-123");
    await page.getByRole("button", { name: "Сохранить новый пароль", exact: true }).click();
    await expect(page.getByText("Временный пароль недействителен или срок его действия истёк", { exact: true })).toBeVisible();
    await expect(page.getByRole("heading", { name: "Восстановление пароля", exact: true })).toBeVisible();
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
});

test("trainer receives a temporary password only after approving a recovery request", async ({ page }, info) => {
    let approved = false;
    await page.addInitScript(() => { localStorage.setItem("accessToken", "trainer-access"); });
    await page.route(url => url.pathname.startsWith("/api/"), route => {
        const path = new URL(route.request().url()).pathname;
        if (path === "/api/account/me") return route.fulfill({ json: {
            id: trainer.id, role: "COACH", trainer: true, phone: "+79990000001",
            ...completedProfileIdentityFixture, status: "ACTIVE", profileCompleted: true, profileVerificationRequired: false,
        } });
        if (path === "/api/trainer/access-requests") return route.fulfill({ json: [{
            id: "recovery-1", ...completedProfileIdentityFixture, phone: "+79991234567",
            purpose: "RESET_PASSWORD", status: approved ? "APPROVED" : "PENDING",
        }] });
        if (path === "/api/trainer/access-requests/recovery-1/review") {
            expect(route.request().postDataJSON()).toEqual({ approve: true });
            approved = true;
            return route.fulfill({ json: { temporaryPassword: secret, expiresAt: "2099-01-01T10:00:00Z" } });
        }
        return route.fulfill({ json: [] });
    });
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByRole("button", { name: /Мои ученики/ }).click();
    await page.getByRole("list", { name: "Заявки на подтверждение" }).getByRole("button").click();
    await expect(page.getByRole("dialog")).toContainText("Восстановление пароля");
    await expect(page.getByLabel("Временный пароль", { exact: true })).toHaveCount(0);
    await page.getByRole("button", { name: "Выдать временный пароль", exact: true }).click();
    await expect(page.getByLabel("Временный пароль", { exact: true })).toHaveText(secret);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: info.outputPath("trainer-temporary-password.png") });
    await page.getByRole("button", { name: "Закрыть", exact: true }).click();
    await page.getByRole("list", { name: "Заявки на подтверждение" }).getByRole("button").click();
    await expect(page.getByLabel("Временный пароль", { exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Выдать новый временный пароль", exact: true })).toBeVisible();
    expect(await page.evaluate(() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } })))
        .not.toContain(secret);
});
